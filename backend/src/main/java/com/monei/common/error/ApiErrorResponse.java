package com.monei.common.error;

import java.util.List;

/**
 * Formato estándar de error de la API de Monei.
 */
public record ApiErrorResponse(String code, String message, List<String> details) {
}
