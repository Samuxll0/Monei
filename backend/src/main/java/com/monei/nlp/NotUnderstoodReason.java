package com.monei.nlp;

/**
 * Causa controlada por la cual el parser no entendió o rechazó un mensaje sin guardar cambios.
 */
public enum NotUnderstoodReason {
    EMPTY_MESSAGE,
    MESSAGE_TOO_LONG,
    MISSING_AMOUNT,
    INVALID_DATE,
    FUTURE_DATE,
    ACCOUNT_AMBIGUOUS,
    ACCOUNT_NOT_FOUND,
    NO_ACTIVE_ACCOUNTS,
    MISSING_CATEGORY_FALLBACK,
    UNEXPECTED_ERROR
}
