package com.monei.users;

import com.monei.auth.AuthenticatedUser;
import com.monei.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/me")
    public ResponseEntity<UserMeResponse> me(@AuthenticationPrincipal AuthenticatedUser authenticatedUser) {
        if (authenticatedUser == null) {
            throw unauthorizedException();
        }
        User user = userRepository.findById(authenticatedUser.userId())
                .filter(found -> found.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(this::unauthorizedException);

        return ResponseEntity.ok(UserMeResponse.from(user));
    }

    private ApiException unauthorizedException() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Debes iniciar sesión para acceder a este recurso.");
    }
}
