package com.monei.nlp;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Resultado de detección de fecha en texto libre ya normalizado.
 */
public record DetectedDate(
        LocalDate date,
        boolean assumedToday,
        DateDetectionStatus status,
        String errorMessage,
        Integer startIndex,
        Integer endIndex
) {
    public DetectedDate {
        Objects.requireNonNull(status, "status no puede ser nulo");
        if (status == DateDetectionStatus.VALID) {
            Objects.requireNonNull(date, "date no puede ser nulo cuando status es VALID");
        } else if (errorMessage == null || errorMessage.isBlank()) {
            throw new IllegalArgumentException(
                    "errorMessage es obligatorio cuando la fecha fue rechazada");
        }
        if ((startIndex == null) != (endIndex == null)) {
            throw new IllegalArgumentException("startIndex y endIndex deben ir juntos");
        }
        if (startIndex != null && (startIndex < 0 || endIndex < startIndex)) {
            throw new IllegalArgumentException("Rango de índices inválido");
        }
    }

    public boolean isValid() {
        return status == DateDetectionStatus.VALID;
    }

    public static DetectedDate valid(
            LocalDate date, boolean assumedToday, Integer startIndex, Integer endIndex) {
        return new DetectedDate(
                date, assumedToday, DateDetectionStatus.VALID, null, startIndex, endIndex);
    }

    public static DetectedDate invalid(String errorMessage, int startIndex, int endIndex) {
        return new DetectedDate(
                null, false, DateDetectionStatus.INVALID_DATE, errorMessage, startIndex, endIndex);
    }

    public static DetectedDate future(String errorMessage, int startIndex, int endIndex) {
        return new DetectedDate(
                null, false, DateDetectionStatus.FUTURE_DATE, errorMessage, startIndex, endIndex);
    }
}
