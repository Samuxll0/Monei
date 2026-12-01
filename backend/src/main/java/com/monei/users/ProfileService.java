package com.monei.users;

import com.monei.auth.AuthenticatedUser;
import com.monei.auth.RefreshTokenRepository;
import com.monei.auth.dto.MessageResponse;
import com.monei.common.error.ApiException;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.users.dto.ChangePasswordRequest;
import com.monei.users.dto.UpdateProfileRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso del perfil autenticado: consulta, edición de nombre y cambio de contraseña.
 */
@Service
public class ProfileService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration FAILED_ATTEMPTS_WINDOW = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public ProfileService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            RateLimiter rateLimiter,
            Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserMeResponse getProfile(Long userId) {
        return UserMeResponse.from(loadActiveUser(userId));
    }

    @Transactional
    public UserMeResponse updateName(Long userId, UpdateProfileRequest request) {
        User user = loadActiveUser(userId);
        user.rename(request.name().trim(), clock.instant());
        User saved = userRepository.save(user);
        return UserMeResponse.from(saved);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public MessageResponse changePassword(AuthenticatedUser currentUser, ChangePasswordRequest request) {
        User user = loadActiveUser(currentUser.userId());
        String rateKey = "change-password:user:" + user.getId();

        if (!rateLimiter.hasAvailableTokens(rateKey)) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "TOO_MANY_REQUESTS",
                    "Has superado el límite de intentos con contraseña incorrecta. Intenta de nuevo en 15 minutos.");
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            rateLimiter.tryConsume(rateKey, MAX_FAILED_ATTEMPTS, FAILED_ATTEMPTS_WINDOW);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "CURRENT_PASSWORD_INVALID",
                    "La contraseña actual es incorrecta.");
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_SAME_AS_CURRENT",
                    "La nueva contraseña debe ser distinta de la actual.");
        }

        Instant now = clock.instant();
        user.changePassword(passwordEncoder.encode(request.newPassword()), now);
        userRepository.save(user);

        if (currentUser.familyId() != null && !currentUser.familyId().isBlank()) {
            refreshTokenRepository.revokeAllActiveByUserIdExceptFamily(
                    user.getId(),
                    currentUser.familyId(),
                    now);
        } else {
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);
        }

        return new MessageResponse("Contraseña actualizada correctamente.");
    }

    private User loadActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(found -> found.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }
}
