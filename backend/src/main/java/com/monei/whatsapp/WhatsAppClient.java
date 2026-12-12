package com.monei.whatsapp;

/**
 * Puerto único de envío de mensajes de WhatsApp para desacoplar el dominio de Meta Cloud API.
 */
public interface WhatsAppClient {

    WhatsAppSendResult sendText(String to, String text);
}
