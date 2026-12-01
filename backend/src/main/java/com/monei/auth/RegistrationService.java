package com.monei.auth;

import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.RegisterRequest;
import com.monei.auth.dto.RegisterResponse;
import com.monei.common.error.ApiException;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.common.validation.EmailDomainValidator;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orquesta el registro de cuentas, verificación de correo y reenvío de enlaces.
 */
@Service
public class RegistrationService {

    private static final int REGISTER_IP_LIMIT = 10;
    private static final Duration REGISTER_IP_WINDOW = Duration.ofHours(1);
    private static final Duration TOKEN_TTL = Duration.ofHours(24);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final int MAX_TOKENS_PER_DAY = 5;
    private static final String RESEND_GENERIC_MESSAGE =
            "Si el correo está registrado y pendiente de verificación, enviamos un nuevo enlace.";

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailDomainValidator emailDomainValidator;
    private final VerificationTokenGenerator tokenGenerator;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String appBaseUrl;

    public RegistrationService(
            UserRepository userRepository,
            EmailVerificationTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            EmailDomainValidator emailDomainValidator,
            VerificationTokenGenerator tokenGenerator,
            RateLimiter rateLimiter,
            ApplicationEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            Clock clock,
            @Value("${monei.app.base-url}") String appBaseUrl) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailDomainValidator = emailDomainValidator;
        this.tokenGenerator = tokenGenerator;
        this.rateLimiter = rateLimiter;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.appBaseUrl = stripTrailingSlash(appBaseUrl);
    }

    public RegisterResponse register(RegisterRequest request, String clientIp) {
        String rateKey = "register:" + (clientIp == null || clientIp.isBlank() ? "unknown" : clientIp);
        if (!rateLimiter.tryConsume(rateKey, REGISTER_IP_LIMIT, REGISTER_IP_WINDOW)) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "TOO_MANY_REQUESTS",
                    "Demasiados intentos de registro. Espera un momento antes de volver a intentarlo.");
        }

        String normalizedName = request.name().trim();
        String normalizedEmail = normalizeEmail(request.email());
        emailDomainValidator.validate(normalizedEmail);

        String passwordHash = passwordEncoder.encode(request.password());
        String rawToken = tokenGenerator.generateRawToken();
        String tokenHash = tokenGenerator.sha256Hex(rawToken);
        Instant now = clock.instant();

        try {
            User savedUser = transactionTemplate.execute(status -> {
                if (userRepository.existsByEmail(normalizedEmail)) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "EMAIL_ALREADY_REGISTERED",
                            "Ya existe una cuenta registrada con ese correo.");
                }
                User user = userRepository.saveAndFlush(new User(normalizedEmail, passwordHash, normalizedName, now));
                EmailVerificationToken token = new EmailVerificationToken(
                        user.getId(),
                        tokenHash,
                        now.plus(TOKEN_TTL),
                        now);
                tokenRepository.save(token);
                eventPublisher.publishEvent(new VerificationEmailRequestedEvent(
                        user.getEmail(),
                        user.getName(),
                        buildVerificationUrl(rawToken)));
                return user;
            });

            return new RegisterResponse(
                    savedUser.getId(),
                    savedUser.getName(),
                    savedUser.getEmail(),
                    savedUser.getStatus());
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_REGISTERED",
                    "Ya existe una cuenta registrada con ese correo.");
        }
    }

    @Transactional
    public MessageResponse verifyEmail(String rawToken) {
        Instant now = clock.instant();
        String tokenHash = tokenGenerator.sha256Hex(rawToken.trim());
        EmailVerificationToken token = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "VERIFICATION_TOKEN_INVALID",
                        "El enlace de verificación no es válido."));

        if (token.isUsed()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VERIFICATION_TOKEN_INVALID",
                    "Este enlace de verificación ya fue usado.");
        }

        if (token.isExpired(now)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VERIFICATION_TOKEN_INVALID",
                    "El enlace de verificación venció. Solicita uno nuevo.");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "VERIFICATION_TOKEN_INVALID",
                        "El enlace de verificación no es válido."));

        token.markUsed(now);
        invalidateUnusedTokens(user.getId(), now);

        if (user.getStatus() != UserStatus.ACTIVE) {
            user.activate(now);
            userRepository.save(user);
            eventPublisher.publishEvent(new UserVerifiedEvent(user.getId(), user.getEmail()));
        }

        return new MessageResponse("Correo verificado, ya puedes iniciar sesión.");
    }

    @Transactional
    public MessageResponse resendVerification(String rawEmail) {
        String normalizedEmail = normalizeEmail(rawEmail);
        Instant now = clock.instant();
        User user = userRepository.findByEmail(normalizedEmail).orElse(null);

        if (user == null || user.getStatus() != UserStatus.PENDING_VERIFICATION) {
            tokenGenerator.sha256Hex(normalizedEmail);
            return new MessageResponse(RESEND_GENERIC_MESSAGE);
        }

        boolean inCooldown = tokenRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .map(lastToken -> now.isBefore(lastToken.getCreatedAt().plus(RESEND_COOLDOWN)))
                .orElse(false);
        if (inCooldown) {
            return new MessageResponse(RESEND_GENERIC_MESSAGE);
        }

        long dailyCount = tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(TOKEN_TTL));
        if (dailyCount >= MAX_TOKENS_PER_DAY) {
            return new MessageResponse(RESEND_GENERIC_MESSAGE);
        }

        invalidateUnusedTokens(user.getId(), now);
        String rawToken = tokenGenerator.generateRawToken();
        String tokenHash = tokenGenerator.sha256Hex(rawToken);
        tokenRepository.save(new EmailVerificationToken(user.getId(), tokenHash, now.plus(TOKEN_TTL), now));
        eventPublisher.publishEvent(new VerificationEmailRequestedEvent(
                user.getEmail(),
                user.getName(),
                buildVerificationUrl(rawToken)));

        return new MessageResponse(RESEND_GENERIC_MESSAGE);
    }

    private void invalidateUnusedTokens(Long userId, Instant now) {
        List<EmailVerificationToken> pendingTokens = tokenRepository.findByUserIdAndUsedAtIsNull(userId);
        for (EmailVerificationToken pendingToken : pendingTokens) {
            pendingToken.markUsed(now);
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String buildVerificationUrl(String rawToken) {
        return appBaseUrl + "/verificar?token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private String stripTrailingSlash(String url) {
        if (url != null && url.endsWith("/")) {
            return url.substring(0, url.length() - 1);
        }
        return url;
    }
}
