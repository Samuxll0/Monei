package com.monei.nlp;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normaliza texto libre para todo el parser de lenguaje natural: minúsculas, sin tildes/diacríticos
 * y espacios colapsados.
 */
public final class TextNormalizer {

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");
    private static final Pattern MULTI_WHITESPACE_PATTERN = Pattern.compile("\\s+");

    private TextNormalizer() {}

    public static String normalize(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String lowercased = input.toLowerCase(Locale.ROOT);
        String decomposed = Normalizer.normalize(lowercased, Normalizer.Form.NFD);
        String withoutDiacritics = DIACRITICS_PATTERN.matcher(decomposed).replaceAll("");
        return MULTI_WHITESPACE_PATTERN.matcher(withoutDiacritics).replaceAll(" ").trim();
    }
}
