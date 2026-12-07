package com.monei.settings;

import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.settings.dto.UpdateUserSettingsRequest;
import com.monei.settings.dto.UserSettingsResponse;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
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

    private final UserSettingsRepository userSettingsRepository;
    private final UserRepository userRepository;

    public UserSettingsService(
            UserSettingsRepository userSettingsRepository,
            UserRepository userRepository) {
        this.userSettingsRepository = userSettingsRepository;
        this.userRepository = userRepository;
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

        if (request != null && request.mainCurrency() != null) {
            Currency currency = parseAllowedCurrency(request.mainCurrency());
            settings.changeMainCurrency(currency);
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

    private Currency parseAllowedCurrency(String rawCurrency) {
        if (!ALLOWED_CURRENCIES.contains(rawCurrency)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Revisa los datos enviados.",
                    List.of("mainCurrency: La moneda principal debe ser COP, USD o EUR."));
        }
        return Currency.valueOf(rawCurrency);
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }
}
