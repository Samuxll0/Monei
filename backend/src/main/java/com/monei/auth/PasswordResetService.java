package com.monei.auth;

import com.monei.auth.dto.ForgotPasswordRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.ResetPasswordRequest;
import com.monei.common.error.ApiException;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orquesta la solicitud de recuperación y el restablecimiento de contraseña con tokens de un solo uso.
 */
@Service
public class PasswordResetService {

    private static final int IP_LIMIT = 10;
    private static final Duration IP_WINDOW = Duration.ofHours(1);
    private static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    private static final Duration COOLDOWN = Duration.ofSeconds(60);
    private static final int MAX_TOKENS_PER_DAY = 5;
    private static final Duration DAILY_WINDOW = Duration.ofHours(24);
    private static final String GENERIC_FORGOT_MESSAGE =
            "Si el correo está registrado, enviamos un enlace para restablecer tu contraseña.";

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final VerificationTokenGenerator tokenGenerator;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final String appBaseUrl;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            EmailVerificationTokenRepository emailVerificationTokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            VerificationTokenGenerator tokenGenerator,
            RateLimiter rateLimiter,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            @Value("${monei.app.base-url}") String appBaseUrl) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.emailVerificationTokenRepository = emailVerificationTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenGenerator = tokenGenerator;
        this.rateLimiter = rateLimiter;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.appBaseUrl = stripTrailingSlash(appBaseUrl);
    }

    @Transactional
    public MessageResponse requestPasswordReset(ForgotPasswordRequest request, String clientIp) {
        String ipKey = "forgot-password:ip:" + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
        if (!rateLimiter.tryConsume(ipKey, IP_LIMIT, IP_WINDOW)) {
            return new MessageResponse(GENERIC_FORGOT_MESSAGE);
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        Instant now = clock.instant();
        User user = userRepository.findByEmail(normalizedEmail).orElse(null);

        if (user == null) {
            // Trabajo criptográfico equivalente para evitar filtrar existencia por tiempos.
            tokenGenerator.sha256Hex(normalizedEmail);
            return new MessageResponse(GENERIC_FORGOT_MESSAGE);
        }

        boolean inCooldown = passwordResetTokenRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .map(lastToken -> now.isBefore(lastToken.getCreatedAt().plus(COOLDOWN)))
                .orElse(false);
        if (inCooldown) {
            return new MessageResponse(GENERIC_FORGOT_MESSAGE);
        }

        long dailyCount = passwordResetTokenRepository.countByUserIdAndCreatedAtAfter(
                user.getId(),
                now.minus(DAILY_WINDOW));
        if (dailyCount >= MAX_TOKENS_PER_DAY) {
            return new MessageResponse(GENERIC_FORGOT_MESSAGE);
        }

        invalidateUnusedResetTokens(user.getId(), now);

        String rawToken = tokenGenerator.generateRawToken();
        String tokenHash = tokenGenerator.sha256Hex(rawToken);
        passwordResetTokenRepository.save(new PasswordResetToken(
                user.getId(),
                tokenHash,
                now.plus(TOKEN_TTL),
                now));

        eventPublisher.publishEvent(new PasswordResetEmailRequestedEvent(
                user.getEmail(),
                user.getName(),
                buildResetUrl(rawToken)));

        return new MessageResponse(GENERIC_FORGOT_MESSAGE);
    }

    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest request) {
        Instant now = clock.instant();
        String tokenHash = tokenGenerator.sha256Hex(request.token().trim());

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> invalidTokenException("El enlace de recuperación no es válido."));

        if (resetToken.isUsed()) {
            throw invalidTokenException("Este enlace de recuperación ya fue usado. Solicita uno nuevo.");
        }

        if (resetToken.isExpired(now)) {
            throw invalidTokenException("El enlace de recuperación venció. Solicita uno nuevo.");
        }

        User user = userRepository.findById(resetToken.getUserId())
                .orElseThrow(() -> invalidTokenException("El enlace de recuperación no es válido."));

        resetToken.markUsed(now);
        invalidateUnusedResetTokens(user.getId(), now);

        user.changePassword(passwordEncoder.encode(request.newPassword()), now);

        if (user.getStatus() != UserStatus.ACTIVE) {
            user.activate(now);
            invalidateUnusedVerificationTokens(user.getId(), now);
            userRepository.save(user);
            eventPublisher.publishEvent(new UserVerifiedEvent(user.getId(), user.getEmail()));
        } else {
            userRepository.save(user);
        }

        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);

        return new MessageResponse("Contraseña actualizada. Ya puedes iniciar sesión con tu nueva contraseña.");
    }

    private void invalidateUnusedResetTokens(Long userId, Instant now) {
        List<PasswordResetToken> pending = passwordResetTokenRepository.findByUserIdAndUsedAtIsNull(userId);
        for (PasswordResetToken token : pending) {
            token.markUsed(now);
        }
    }

    private void invalidateUnusedVerificationTokens(Long userId, Instant now) {
        List<EmailVerificationToken> pending = emailVerificationTokenRepository.findByUserIdAndUsedAtIsNull(userId);
        for (EmailVerificationToken token : pending) {
            token.markUsed(now);
        }
    }

    private ApiException invalidTokenException(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "RESET_TOKEN_INVALID", message);
    }

    private String buildResetUrl(String rawToken) {
        return appBaseUrl + "/restablecer?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private String stripTrailingSlash(String url) {
        if (url != null && url.endsWith("/")) {
            return url.substring(0, url.length() - 1);
        }
        return url;
    }
}
