package com.monei.tags;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Utilidad de normalización y comparación de etiquetas sin mayúsculas ni tildes.
 */
public final class TagNormalizer {

    public static final int MAX_TAG_LENGTH = 30;
    public static final int MAX_TAGS_PER_TRANSACTION = 10;

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private TagNormalizer() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("#", "").trim().toLowerCase(Locale.ROOT);
    }

    public static String comparisonKey(String raw) {
        String normalized = normalize(raw);
        String decomposed = Normalizer.normalize(normalized, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("");
    }
}
