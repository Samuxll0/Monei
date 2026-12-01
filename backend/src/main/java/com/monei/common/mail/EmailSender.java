package com.monei.common.mail;

/**
 * Puerto único para el envío de correos electrónicos.
 */
public interface EmailSender {

    void send(EmailMessage message);
}
