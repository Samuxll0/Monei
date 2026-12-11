package com.monei.nlp;

/**
 * Códigos estructurados de las suposiciones o ambigüedades aplicadas al interpretar un mensaje.
 */
public enum ParseAssumptionCode {
    TYPE_ASSUMED_EXPENSE,
    TYPE_AMBIGUOUS,
    CATEGORY_FALLBACK_OTHER,
    ACCOUNT_ASSUMED_DEFAULT,
    ACCOUNT_AMBIGUOUS_DEFAULT_USED,
    DATE_ASSUMED_TODAY
}
