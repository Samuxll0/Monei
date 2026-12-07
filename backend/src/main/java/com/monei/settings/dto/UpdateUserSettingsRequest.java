package com.monei.settings.dto;

/**
 * Solicitud parcial para actualizar la configuración del usuario autenticado.
 */
public record UpdateUserSettingsRequest(String mainCurrency) {
}
