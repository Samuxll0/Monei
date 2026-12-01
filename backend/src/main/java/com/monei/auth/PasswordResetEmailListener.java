package com.monei.auth;

import com.monei.common.mail.EmailMessage;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

/**
 * Envía el enlace de recuperación de contraseña tras el commit de forma asíncrona.
 */
@Component
public class PasswordResetEmailListener {

    private final RetryableEmailSupport retryableEmailSupport;

    public PasswordResetEmailListener(RetryableEmailSupport retryableEmailSupport) {
        this.retryableEmailSupport = retryableEmailSupport;
    }

    @Async("mailExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(PasswordResetEmailRequestedEvent event) {
        retryableEmailSupport.sendWithRetry(buildMessage(event), "recuperación");
    }

    private EmailMessage buildMessage(PasswordResetEmailRequestedEvent event) {
        String safeName = HtmlUtils.htmlEscape(event.recipientName());
        String safeUrl = HtmlUtils.htmlEscape(event.resetUrl());

        String textBody = """
                Hola %s,

                Recibimos una solicitud para restablecer tu contraseña en Monei.
                Abre este enlace dentro de los próximos 30 minutos para definir una nueva contraseña:

                %s

                Si no solicitaste este cambio, puedes ignorar este mensaje. Tu contraseña actual seguirá funcionando.
                """.formatted(event.recipientName(), event.resetUrl());

        String htmlBody = """
                <!doctype html>
                <html lang="es">
                <body style="font-family: Arial, sans-serif; background-color: #f8fafc; color: #0f172a; padding: 20px;">
                  <div style="max-width: 480px; margin: 0 auto; background: #ffffff; border-radius: 12px; padding: 24px; border: 1px solid #e2e8f0;">
                    <h1 style="font-size: 20px; margin: 0 0 12px; color: #0f766e;">Restablece tu contraseña en Monei</h1>
                    <p style="font-size: 15px; line-height: 1.5; margin: 0 0 16px;">Hola %s,</p>
                    <p style="font-size: 15px; line-height: 1.5; margin: 0 0 20px;">
                      Haz clic en el botón para elegir una nueva contraseña. Por seguridad, este enlace es de un solo uso y vence en 30 minutos.
                    </p>
                    <p style="margin: 0 0 20px;">
                      <a href="%s" style="display: inline-block; background-color: #0f766e; color: #ffffff; text-decoration: none; padding: 12px 20px; border-radius: 8px; font-weight: bold;">
                        Restablecer contraseña
                      </a>
                    </p>
                    <p style="font-size: 13px; color: #475569; margin: 0 0 12px;">
                      Si el botón no funciona, copia y pega este enlace en tu navegador:<br/>
                      <span style="word-break: break-all;">%s</span>
                    </p>
                    <p style="font-size: 13px; color: #475569; margin: 0;">
                      Si no pediste cambiar tu contraseña, ignora este correo.
                    </p>
                  </div>
                </body>
                </html>
                """.formatted(safeName, safeUrl, safeUrl);

        return new EmailMessage(
                event.recipientEmail(),
                "Restablece tu contraseña en Monei",
                htmlBody,
                textBody);
    }
}
