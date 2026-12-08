package com.monei.settings;

import com.monei.accounts.AccountRepository;
import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.settings.dto.UpdateUserSettingsRequest;
import com.monei.settings.dto.UserSettingsResponse;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso para consultar y actualizar la configuración personal del usuario.
 */
@Service
public class UserSettingsService {

    private static final Set<String> ALLOWED_CURRENCIES = Set.of("COP", "USD", "EUR");
    private static final Set<String> ALLOWED_DATE_FORMATS = Set.of("DD/MM/YYYY", "MM/DD/YYYY", "YYYY-MM-DD");
    private static final Set<String> ALLOWED_THEMES = Set.of("LIGHT", "DARK", "SYSTEM");
    private static final int MIN_MONTH_START_DAY = 1;
    private static final int MAX_MONTH_START_DAY = 28;

    private final UserSettingsRepository userSettingsRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;

    public UserSettingsService(
            UserSettingsRepository userSettingsRepository,
            UserRepository userRepository,
            AccountRepository accountRepository) {
        this.userSettingsRepository = userSettingsRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional
    public UserSettingsResponse getSettings(Long userId) {
        verifyActiveUser(userId);
        return UserSettingsResponse.from(getOrCreateSettings(userId));
    }

    @Transactional
    public UserSettingsResponse updateSettings(Long userId, UpdateUserSettingsRequest request) {
        verifyActiveUser(userId);
        UserSettings settings = getOrCreateSettings(userId);

        if (request != null) {
            List<String> errors = new ArrayList<>();
            Currency nextCurrency = null;
            String nextDateFormat = null;
            Integer nextMonthStartDay = null;
            ThemeOption nextTheme = null;

            if (request.mainCurrency() != null) {
                if (!ALLOWED_CURRENCIES.contains(request.mainCurrency())) {
                    errors.add("mainCurrency: La moneda principal debe ser COP, USD o EUR.");
                } else {
                    nextCurrency = Currency.valueOf(request.mainCurrency());
                }
            }

            if (request.dateFormat() != null) {
                if (!ALLOWED_DATE_FORMATS.contains(request.dateFormat())) {
                    errors.add("dateFormat: El formato de fecha debe ser DD/MM/YYYY, MM/DD/YYYY o YYYY-MM-DD.");
                } else {
                    nextDateFormat = request.dateFormat();
                }
            }

            if (request.monthStartDay() != null) {
                int day = request.monthStartDay();
                if (day < MIN_MONTH_START_DAY || day > MAX_MONTH_START_DAY) {
                    errors.add("monthStartDay: El día de inicio del mes debe estar entre 1 y 28.");
                } else {
                    nextMonthStartDay = day;
                }
            }

            if (request.theme() != null) {
                if (!ALLOWED_THEMES.contains(request.theme())) {
                    errors.add("theme: El tema debe ser LIGHT, DARK o SYSTEM.");
                } else {
                    nextTheme = ThemeOption.valueOf(request.theme());
                }
            }

            if (!errors.isEmpty()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Revisa los datos enviados.",
                        errors);
            }

            if (Boolean.TRUE.equals(request.onboardingCompleted())
                    && !accountRepository.existsByUserIdAndArchivedFalse(userId)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "ONBOARDING_REQUIRES_ACCOUNT",
                        "Debes crear al menos una cuenta activa antes de finalizar la configuración inicial.");
            }

            if (nextCurrency != null) {
                settings.changeMainCurrency(nextCurrency);
            }
            if (nextDateFormat != null) {
                settings.changeDateFormat(nextDateFormat);
            }
            if (nextMonthStartDay != null) {
                settings.changeMonthStartDay(nextMonthStartDay);
            }
            if (nextTheme != null) {
                settings.changeTheme(nextTheme);
            }
            if (request.tutorialCompleted() != null) {
                settings.changeTutorialCompleted(request.tutorialCompleted());
            }
            if (request.onboardingCompleted() != null) {
                settings.changeOnboardingCompleted(request.onboardingCompleted());
            }
        }

        UserSettings saved = userSettingsRepository.saveAndFlush(settings);
        return UserSettingsResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Currency getMainCurrency(Long userId) {
        return userSettingsRepository.findByUserId(userId)
                .map(UserSettings::getMainCurrency)
                .orElse(Currency.COP);
    }

    @Transactional(readOnly = true)
    public int getMonthStartDay(Long userId) {
        return userSettingsRepository.findByUserId(userId)
                .map(UserSettings::getMonthStartDay)
                .orElse((int) UserSettings.DEFAULT_MONTH_START_DAY);
    }

    private UserSettings getOrCreateSettings(Long userId) {
        return userSettingsRepository.findByUserId(userId)
                .orElseGet(() -> createDefaultSettings(userId));
    }

    private UserSettings createDefaultSettings(Long userId) {
        try {
            return userSettingsRepository.saveAndFlush(new UserSettings(userId));
        } catch (DataIntegrityViolationException ex) {
            return userSettingsRepository.findByUserId(userId)
                    .orElseThrow(() -> ex);
        }
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }
}
