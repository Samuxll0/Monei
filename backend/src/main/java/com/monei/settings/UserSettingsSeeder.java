package com.monei.settings;

import com.monei.auth.UserVerifiedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Crea la configuración predeterminada dentro de la misma transacción de verificación de correo.
 */
@Component
public class UserSettingsSeeder {

    private final UserSettingsRepository userSettingsRepository;

    public UserSettingsSeeder(UserSettingsRepository userSettingsRepository) {
        this.userSettingsRepository = userSettingsRepository;
    }

    @EventListener
    public void onUserVerified(UserVerifiedEvent event) {
        Long userId = event.userId();
        if (userSettingsRepository.existsByUserId(userId)) {
            return;
        }
        userSettingsRepository.save(new UserSettings(userId));
    }
}
