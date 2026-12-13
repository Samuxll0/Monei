package com.monei.whatsapp;

import com.monei.auth.VerificationTokenGenerator;
import com.monei.common.error.ApiException;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import com.monei.whatsapp.dto.WhatsAppLinkCodeResponse;
import com.monei.whatsapp.dto.WhatsAppLinkStatusResponse;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gestiona la generación de códigos de vinculación de WhatsApp, consulta de estado,
 * verificación entrante y desvinculación segura.
 */
@Service
public class WhatsAppLinkService {

    public static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final int CODE_BOUND = 1_000_000;
    private static final String UNLINKED_STATUS = "UNLINKED";
    private static final Logger log = LoggerFactory.getLogger(WhatsAppLinkService.class);

    private final WhatsAppLinkRepository linkRepository;
    private final UserRepository userRepository;
    private final VerificationTokenGenerator tokenGenerator;
    private final WhatsAppProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public WhatsAppLinkService(
            WhatsAppLinkRepository linkRepository,
            UserRepository userRepository,
            VerificationTokenGenerator tokenGenerator,
            WhatsAppProperties properties,
            Clock clock) {
        this.linkRepository = linkRepository;
        this.userRepository = userRepository;
        this.tokenGenerator = tokenGenerator;
        this.properties = properties;
        this.clock = clock;
    }

    public enum VerificationOutcome {
        LINKED_SUCCESS,
        ALREADY_LINKED_ELSEWHERE,
        INVALID_OR_EXPIRED,
        USER_NOT_ACTIVE
    }

    @Transactional
    public WhatsAppLinkCodeResponse generateCode(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(ApiException::unauthorized);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "USER_NOT_ACTIVE",
                    "Tu cuenta debe estar activa para vincular WhatsApp.");
        }

        Optional<WhatsAppLink> existing = linkRepository.findByUserId(userId);
        if (existing.isPresent() && existing.get().getStatus() == WhatsAppLinkStatus.LINKED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "WHATSAPP_ALREADY_LINKED",
                    "Ya tienes un número de WhatsApp vinculado a tu cuenta.");
        }

        String rawCode = String.format("%06d", secureRandom.nextInt(CODE_BOUND));
        String codeHash = tokenGenerator.sha256Hex(rawCode);
        Instant now = clock.instant();
        Instant expiresAt = now.plus(CODE_TTL);

        WhatsAppLink link = existing.orElseGet(() -> new WhatsAppLink(userId, codeHash, expiresAt, now));
        if (existing.isPresent()) {
            link.assignPendingCode(codeHash, expiresAt, now);
        }
        linkRepository.save(link);

        log.info("Código de vinculación de WhatsApp generado para userId={}", userId);
        return new WhatsAppLinkCodeResponse(
                rawCode,
                expiresAt,
                (int) CODE_TTL.toSeconds(),
                resolveBotDisplayPhone());
    }

    @Transactional(readOnly = true)
    public WhatsAppLinkStatusResponse getStatus(Long userId) {
        userRepository.findById(userId).orElseThrow(ApiException::unauthorized);

        Instant now = clock.instant();
        String botPhone = resolveBotDisplayPhone();
        Optional<WhatsAppLink> existing = linkRepository.findByUserId(userId);
        if (existing.isEmpty()) {
            return new WhatsAppLinkStatusResponse(false, UNLINKED_STATUS, null, null, null, botPhone);
        }

        WhatsAppLink link = existing.get();
        if (link.getStatus() == WhatsAppLinkStatus.LINKED) {
            return new WhatsAppLinkStatusResponse(
                    true,
                    WhatsAppLinkStatus.LINKED.name(),
                    PhoneNumberNormalizer.mask(link.getPhoneE164()),
                    link.getLinkedAt(),
                    null,
                    botPhone);
        }

        Instant pendingExpiresAt = link.getCodeExpiresAt() != null && link.getCodeExpiresAt().isAfter(now)
                ? link.getCodeExpiresAt()
                : null;
        String status = pendingExpiresAt != null ? WhatsAppLinkStatus.PENDING.name() : UNLINKED_STATUS;
        return new WhatsAppLinkStatusResponse(false, status, null, null, pendingExpiresAt, botPhone);
    }

    @Transactional
    public void unlink(Long userId) {
        userRepository.findById(userId).orElseThrow(ApiException::unauthorized);
        linkRepository.deleteByUserId(userId);
        log.info("Número de WhatsApp desvinculado para userId={}", userId);
    }

    @Transactional
    public VerificationOutcome verifyAndLink(String normalizedPhoneE164, String rawCode) {
        if (linkRepository.findByPhoneE164AndStatus(normalizedPhoneE164, WhatsAppLinkStatus.LINKED).isPresent()) {
            log.info(
                    "Intento de vinculación rechazado para número ya vinculado phone={}",
                    PhoneNumberNormalizer.mask(normalizedPhoneE164));
            return VerificationOutcome.ALREADY_LINKED_ELSEWHERE;
        }

        String codeHash = tokenGenerator.sha256Hex(rawCode);
        Optional<WhatsAppLink> maybeLink = linkRepository.findByCodeHash(codeHash);
        if (maybeLink.isEmpty()) {
            return VerificationOutcome.INVALID_OR_EXPIRED;
        }

        WhatsAppLink link = maybeLink.get();
        Instant now = clock.instant();
        if (link.getStatus() != WhatsAppLinkStatus.PENDING
                || link.getCodeExpiresAt() == null
                || !link.getCodeExpiresAt().isAfter(now)) {
            if (link.getStatus() == WhatsAppLinkStatus.PENDING) {
                link.clearCode(now);
                linkRepository.save(link);
            }
            return VerificationOutcome.INVALID_OR_EXPIRED;
        }

        User user = userRepository.findById(link.getUserId()).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return VerificationOutcome.USER_NOT_ACTIVE;
        }

        link.markLinked(normalizedPhoneE164, now);
        linkRepository.saveAndFlush(link);

        log.info(
                "Número de WhatsApp vinculado exitosamente userId={} phone={}",
                user.getId(),
                PhoneNumberNormalizer.mask(normalizedPhoneE164));
        return VerificationOutcome.LINKED_SUCCESS;
    }

    private String resolveBotDisplayPhone() {
        String configured = properties.getDisplayPhone();
        if (configured == null || configured.isBlank()) {
            return null;
        }
        return configured.trim();
    }
}
