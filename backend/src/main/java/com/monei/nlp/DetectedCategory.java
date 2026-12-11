package com.monei.nlp;

/**
 * Resultado de detección de categoría del movimiento junto con la palabra que activó la regla.
 */
public record DetectedCategory(
        CategoryCandidate category,
        String matchedKeyword,
        boolean fallback
) {
}
