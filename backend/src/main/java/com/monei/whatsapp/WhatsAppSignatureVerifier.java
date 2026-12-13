package com.monei.whatsapp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Valida en tiempo constante el token de verificación GET y la firma HMAC-SHA256
 * ({@code X-Hub-Signature-256}) sobre el cuerpo crudo recibido de Meta.
 */
@Component
public class WhatsAppSignatureVerifier {

    private static final String SIGNATURE_PREFIX = "sha256=";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final HexFormat HEX_LOWER = HexFormat.of();

    private final WhatsAppProperties properties;

    public WhatsAppSignatureVerifier(WhatsAppProperties properties) {
        this.properties = properties;
    }

    public boolean isValidVerifyToken(String providedToken) {
        String expectedToken = properties.getVerifyToken();
        if (expectedToken == null || expectedToken.isBlank() || providedToken == null || providedToken.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8));
    }

    public boolean isValidSignature(byte[] rawBody, String signatureHeader) {
        String appSecret = properties.getAppSecret();
        if (appSecret == null || appSecret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }
        if (!signatureHeader.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }

        byte[] payload = rawBody == null ? new byte[0] : rawBody;
        String expectedSignature = computeSignature(payload, appSecret);
        return MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8));
    }

    public static String computeSignature(byte[] rawBody, String appSecret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec keySpec = new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
            mac.init(keySpec);
            byte[] payload = rawBody == null ? new byte[0] : rawBody;
            byte[] digest = mac.doFinal(payload);
            return SIGNATURE_PREFIX + HEX_LOWER.formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No fue posible inicializar HmacSHA256.", ex);
        }
    }
}
