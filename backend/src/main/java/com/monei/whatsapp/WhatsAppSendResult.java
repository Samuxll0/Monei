package com.monei.whatsapp;

/**
 * Resultado controlado del envío de un mensaje de texto mediante {@link WhatsAppClient}.
 */
public record WhatsAppSendResult(
        boolean sent,
        String recipientE164,
        String providerMessageId,
        boolean retryableError,
        Integer httpStatus,
        Integer providerErrorCode,
        String errorSummary
) {
    public static WhatsAppSendResult success(String recipientE164, String providerMessageId) {
        return new WhatsAppSendResult(
                true, recipientE164, providerMessageId, false, 200, null, null);
    }

    public static WhatsAppSendResult failure(
            String recipientE164,
            boolean retryableError,
            Integer httpStatus,
            Integer providerErrorCode,
            String errorSummary) {
        return new WhatsAppSendResult(
                false, recipientE164, null, retryableError, httpStatus, providerErrorCode, errorSummary);
    }
}
