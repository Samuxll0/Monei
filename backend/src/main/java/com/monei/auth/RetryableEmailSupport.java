package com.monei.auth;

import com.monei.common.mail.EmailMessage;
import com.monei.common.mail.EmailSender;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Envía correos de autenticación con hasta 3 intentos y espera creciente sin exponer direcciones en logs.
 */
@Component
class RetryableEmailSupport {

    private static final Logger log = LoggerFactory.getLogger(RetryableEmailSupport.class);
    private static final int MAX_ATTEMPTS = 3;

    private final EmailSender emailSender;
    private final List<Long> retryDelaysMs;

    RetryableEmailSupport(
            EmailSender emailSender,
            @Value("${monei.mail.retry-delays-ms:1000,3000}") String retryDelaysConfig) {
        this.emailSender = emailSender;
        this.retryDelaysMs = Arrays.stream(retryDelaysConfig.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .toList();
    }

    void sendWithRetry(EmailMessage message, String emailPurpose) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                emailSender.send(message);
                return;
            } catch (RuntimeException ex) {
                if (attempt >= MAX_ATTEMPTS) {
                    log.warn("No se pudo enviar el correo de {} a {} tras {} intentos.",
                            emailPurpose, maskEmail(message.to()), MAX_ATTEMPTS);
                    return;
                }
                sleepBeforeRetry(attempt);
            }
        }
    }

    private void sleepBeforeRetry(int attempt) {
        if (retryDelaysMs.isEmpty()) {
            return;
        }
        int index = Math.min(attempt - 1, retryDelaysMs.size() - 1);
        long delayMs = retryDelaysMs.get(index);
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private String maskEmail(String email) {
        if (email == null) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at <= 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
