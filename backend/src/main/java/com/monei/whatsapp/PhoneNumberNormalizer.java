package com.monei.whatsapp;

import java.util.regex.Pattern;

/**
 * Normalizador único a formato E.164 (por ejemplo {@code +573001234567}) y enmascarador seguro
 * para registros del módulo WhatsApp.
 */
public final class PhoneNumberNormalizer {

    private static final Pattern SEPARATORS_PATTERN = Pattern.compile("[\\s\\-().]+");
    private static final Pattern STRICT_E164_PATTERN = Pattern.compile("^\\+[1-9]\\d{7,14}$");

    private PhoneNumberNormalizer() {}

    public static String normalizeToE164(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new IllegalArgumentException("El número de teléfono es obligatorio.");
        }

        String cleaned = SEPARATORS_PATTERN.matcher(rawPhone.trim()).replaceAll("");
        if (cleaned.startsWith("00")) {
            cleaned = "+" + cleaned.substring(2);
        }

        String candidate;
        if (cleaned.startsWith("+")) {
            candidate = cleaned;
        } else if (cleaned.length() == 10 && cleaned.startsWith("3") && allDigits(cleaned)) {
            candidate = "+57" + cleaned;
        } else if (cleaned.length() == 12 && cleaned.startsWith("57") && allDigits(cleaned)) {
            candidate = "+" + cleaned;
        } else {
            throw new IllegalArgumentException(
                    "Formato de teléfono inválido. Usa formato E.164 (ej. +573001234567) o móvil colombiano de 10 dígitos.");
        }

        if (!STRICT_E164_PATTERN.matcher(candidate).matches()) {
            throw new IllegalArgumentException(
                    "El número de teléfono no cumple el formato E.164 válido (ej. +573001234567).");
        }
        return candidate;
    }

    public static String mask(String phone) {
        if (phone == null || phone.isBlank()) {
            return "***";
        }
        String compact = SEPARATORS_PATTERN.matcher(phone.trim()).replaceAll("");
        if (compact.length() < 7) {
            return "***";
        }
        String prefix = compact.startsWith("+") ? compact.substring(0, 3) : "***";
        String suffix = compact.substring(compact.length() - 4);
        return prefix + "***" + suffix;
    }

    private static boolean allDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
