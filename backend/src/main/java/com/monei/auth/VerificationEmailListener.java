package com.monei.auth;

import com.monei.common.mail.EmailMessage;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

/**
 * Envía el correo de verificación tras el commit, de forma asíncrona y con reintentos crecientes.
 */
@Component
public class VerificationEmailListener {

    private final RetryableEmailSupport retryableEmailSupport;

    public VerificationEmailListener(RetryableEmailSupport retryableEmailSupport) {
        this.retryableEmailSupport = retryableEmailSupport;
    }

    @Async("mailExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(VerificationEmailRequestedEvent event) {
        retryableEmailSupport.sendWithRetry(buildMessage(event), "verificación");
    }

    private EmailMessage buildMessage(VerificationEmailRequestedEvent event) {
        String safeName = HtmlUtils.htmlEscape(event.recipientName());
        String safeUrl = HtmlUtils.htmlEscape(event.verificationUrl());

        String textBody = """
                Hola %s,

                Gracias por registrarte en Monei. Para activar tu cuenta, abre este enlace dentro de las próximas 24 horas:

                %s

                Si no creaste esta cuenta, puedes ignorar este mensaje.
                """.formatted(event.recipientName(), event.verificationUrl());

        String htmlBody = """
                <!doctype html>
                <html lang="es">
                <body style="font-family: Arial, sans-serif; background-color: #f8fafc; color: #0f172a; padding: 20px;">
                  <div style="max-width: 480px; margin: 0 auto; background: #ffffff; border-radius: 12px; padding: 24px; border: 1px solid #e2e8f0;">
                    <h1 style="font-size: 20px; margin: 0 0 12px; color: #0f766e;">Confirma tu correo en Monei</h1>
                    <p style="font-size: 15px; line-height: 1.5; margin: 0 0 16px;">Hola %s,</p>
                    <p style="font-size: 15px; line-height: 1.5; margin: 0 0 20px;">
                      Para activar tu cuenta y empezar a usar Monei, confirma tu correo haciendo clic en el botón. El enlace vence en 24 horas.
                    </p>
                    <p style="margin: 0 0 20px;">
                      <a href="%s" style="display: inline-block; background-color: #0f766e; color: #ffffff; text-decoration: none; padding: 12px 20px; border-radius: 8px; font-weight: bold;">
                        Verificar mi correo
                      </a>
                    </p>
                    <p style="font-size: 13px; color: #475569; margin: 0;">
                      Si el botón no funciona, copia y pega este enlace en tu navegador:<br/>
                      <span style="word-break: break-all;">%s</span>
                    </p>
                  </div>
                </body>
                </html>
                """.formatted(safeName, safeUrl, safeUrl);

        return new EmailMessage(
                event.recipientEmail(),
                "Confirma tu correo en Monei",
                htmlBody,
                textBody);
    }
}
