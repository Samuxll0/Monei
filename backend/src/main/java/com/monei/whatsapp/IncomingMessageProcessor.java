package com.monei.whatsapp;

/**
 * Procesador asíncrono de mensajes entrantes normalizados desde WhatsApp.
 */
public interface IncomingMessageProcessor {

    void process(IncomingMessage message);
}
