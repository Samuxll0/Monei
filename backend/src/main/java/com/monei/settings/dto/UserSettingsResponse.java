package com.monei.settings.dto;

import com.monei.common.Currency;
import com.monei.settings.ThemeOption;
import com.monei.settings.UserSettings;

/**
 * Representación pública de la configuración del usuario autenticado.
 */
public record UserSettingsResponse(
        Currency mainCurrency,
        String dateFormat,
        int monthStartDay,
        ThemeOption theme,
        boolean onboardingCompleted,
        boolean tutorialCompleted) {

    public static UserSettingsResponse from(UserSettings settings) {
        return new UserSettingsResponse(
                settings.getMainCurrency(),
                settings.getDateFormat(),
                settings.getMonthStartDay(),
                settings.getTheme(),
                settings.isOnboardingCompleted(),
                settings.isTutorialCompleted());
    }
}
