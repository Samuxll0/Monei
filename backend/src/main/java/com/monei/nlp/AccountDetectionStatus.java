package com.monei.nlp;

/**
 * Estado de resolución de la cuenta financiera desde texto libre.
 */
public enum AccountDetectionStatus {
    MATCHED,
    AMBIGUOUS,
    NOT_FOUND,
    NO_ACTIVE_ACCOUNTS
}
