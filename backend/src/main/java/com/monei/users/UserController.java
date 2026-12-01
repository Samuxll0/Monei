package com.monei.users;

import com.monei.auth.CurrentUserProvider;
import com.monei.auth.dto.MessageResponse;
import com.monei.users.dto.ChangePasswordRequest;
import com.monei.users.dto.UpdateProfileRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados del perfil del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final ProfileService profileService;
    private final CurrentUserProvider currentUserProvider;

    public UserController(ProfileService profileService, CurrentUserProvider currentUserProvider) {
        this.profileService = profileService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/me")
    public ResponseEntity<UserMeResponse> me() {
        return ResponseEntity.ok(profileService.getProfile(currentUserProvider.requireUserId()));
    }

    @PatchMapping("/me")
    public ResponseEntity<UserMeResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(profileService.updateName(currentUserProvider.requireUserId(), request));
    }

    @PostMapping("/me/password")
    public ResponseEntity<MessageResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(profileService.changePassword(currentUserProvider.requireCurrentUser(), request));
    }
}
