package com.monei.nlp;

/**
 * Estado de la resolución de fecha de un movimiento desde texto libre.
 */
public enum DateDetectionStatus {
    VALID,
    INVALID_DATE,
    FUTURE_DATE
}
