package com.monei.common.mail;

/**
 * Mensaje de correo electrónico saliente con contenido HTML y texto plano.
 */
public record EmailMessage(String to, String subject, String htmlBody, String textBody) {
}
