package com.monei.auth;

import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Elimina cuentas pendientes con más de 7 días sin verificar para liberar el correo.
 */
@Component
public class PendingUserCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(PendingUserCleanupJob.class);
    private static final Duration RETENTION = Duration.ofDays(7);

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final Clock clock;

    public PendingUserCleanupJob(
            UserRepository userRepository,
            EmailVerificationTokenRepository tokenRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "America/Bogota")
    @Transactional
    public int deleteExpiredPendingUsers() {
        Instant cutoff = clock.instant().minus(RETENTION);
        List<User> expiredUsers = userRepository.findByStatusAndCreatedAtBefore(
                UserStatus.PENDING_VERIFICATION,
                cutoff);
        if (expiredUsers.isEmpty()) {
            return 0;
        }
        List<Long> userIds = expiredUsers.stream().map(User::getId).toList();
        passwordResetTokenRepository.deleteByUserIdIn(userIds);
        tokenRepository.deleteByUserIdIn(userIds);
        userRepository.deleteAllInBatch(expiredUsers);
        log.info("Limpieza diaria: eliminadas {} cuentas pendientes expiradas.", expiredUsers.size());
        return expiredUsers.size();
    }
}
