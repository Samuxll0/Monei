package com.monei.settings.dto;

/**
 * Solicitud parcial para actualizar la configuración del usuario autenticado.
 */
public record UpdateUserSettingsRequest(
        String mainCurrency,
        String dateFormat,
        Integer monthStartDay,
        String theme,
        Boolean tutorialCompleted,
        Boolean onboardingCompleted) {
}
