package com.monei.settings;

import com.monei.auth.CurrentUserProvider;
import com.monei.settings.dto.UpdateUserSettingsRequest;
import com.monei.settings.dto.UserSettingsResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados para consultar y actualizar la configuración del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/settings")
public class UserSettingsController {

    private final UserSettingsService userSettingsService;
    private final CurrentUserProvider currentUserProvider;

    public UserSettingsController(
            UserSettingsService userSettingsService,
            CurrentUserProvider currentUserProvider) {
        this.userSettingsService = userSettingsService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ResponseEntity<UserSettingsResponse> getSettings() {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(userSettingsService.getSettings(userId));
    }

    @PatchMapping
    public ResponseEntity<UserSettingsResponse> updateSettings(
            @RequestBody(required = false) UpdateUserSettingsRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(userSettingsService.updateSettings(userId, request));
    }
}
