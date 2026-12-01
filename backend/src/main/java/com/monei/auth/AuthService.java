package com.monei.auth;

import com.monei.auth.dto.LoginRequest;
import com.monei.common.error.ApiException;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de inicio de sesión y rotación segura de refresh tokens.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_USER_AGENT_LENGTH = 255;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final VerificationTokenGenerator tokenGenerator;
    private final JwtService jwtService;
    private final IpTruncator ipTruncator;
    private final Clock clock;
    private final long refreshTokenDays;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            VerificationTokenGenerator tokenGenerator,
            JwtService jwtService,
            IpTruncator ipTruncator,
            Clock clock,
            @Value("${monei.jwt.refresh-token-days:14}") long refreshTokenDays) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenGenerator = tokenGenerator;
        this.jwtService = jwtService;
        this.ipTruncator = ipTruncator;
        this.clock = clock;
        this.refreshTokenDays = refreshTokenDays;
        this.dummyPasswordHash = passwordEncoder.encode("monei-dummy-password-timing-guard");
    }

    public record AuthSessionResult(String accessToken, String rawRefreshToken) {
    }

    @Transactional
    public AuthSessionResult login(LoginRequest request, String userAgent, String clientIp) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);

        // Ejecuta siempre BCrypt para igualar tiempos ante correos existentes e inexistentes.
        String targetHash = userOpt.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), targetHash);

        if (userOpt.isEmpty() || !passwordMatches) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_CREDENTIALS",
                    "Correo o contraseña incorrectos.");
        }

        User user = userOpt.get();
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "EMAIL_NOT_VERIFIED",
                    "Debes verificar tu correo antes de iniciar sesión.");
        }

        Instant now = clock.instant();
        String familyId = UUID.randomUUID().toString();
        String rawRefreshToken = issueRefreshToken(user.getId(), familyId, userAgent, clientIp, now);
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), familyId);

        return new AuthSessionResult(accessToken, rawRefreshToken);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthSessionResult refresh(String rawRefreshToken, String userAgent, String clientIp) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefreshException();
        }

        String tokenHash = tokenGenerator.sha256Hex(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(this::invalidRefreshException);

        Instant now = clock.instant();

        if (existing.isRevoked()) {
            refreshTokenRepository.revokeActiveByFamilyId(existing.getFamilyId(), now);
            log.warn("Reuso de refresh token detectado; familia revocada: familyId={}", existing.getFamilyId());
            throw invalidRefreshException();
        }

        if (existing.isExpired(now)) {
            existing.revoke(now);
            refreshTokenRepository.save(existing);
            throw invalidRefreshException();
        }

        Optional<User> userOpt = userRepository.findById(existing.getUserId());
        if (userOpt.isEmpty() || userOpt.get().getStatus() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeActiveByFamilyId(existing.getFamilyId(), now);
            throw invalidRefreshException();
        }

        User user = userOpt.get();
        existing.markRotated(now);
        refreshTokenRepository.save(existing);

        String newRawRefreshToken = issueRefreshToken(
                user.getId(),
                existing.getFamilyId(),
                userAgent,
                clientIp,
                now);
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), existing.getFamilyId());

        return new AuthSessionResult(accessToken, newRawRefreshToken);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = tokenGenerator.sha256Hex(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash)
                .filter(token -> !token.isRevoked())
                .ifPresent(token -> {
                    token.revoke(clock.instant());
                    refreshTokenRepository.save(token);
                });
    }

    private String issueRefreshToken(
            Long userId,
            String familyId,
            String userAgent,
            String clientIp,
            Instant now) {
        String rawToken = tokenGenerator.generateRawToken();
        RefreshToken entity = new RefreshToken(
                userId,
                familyId,
                tokenGenerator.sha256Hex(rawToken),
                now.plus(refreshTokenDays, ChronoUnit.DAYS),
                truncateUserAgent(userAgent),
                ipTruncator.truncate(clientIp),
                now);
        refreshTokenRepository.save(entity);
        return rawToken;
    }

    private ApiException invalidRefreshException() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_REFRESH_TOKEN",
                "Tu sesión expiró. Inicia sesión de nuevo.");
    }

    private String truncateUserAgent(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return null;
        }
        String trimmed = userAgent.trim();
        return trimmed.length() <= MAX_USER_AGENT_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
