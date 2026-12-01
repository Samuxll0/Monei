package com.monei.auth.dto;

import com.monei.common.validation.ValidPassword;
import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud pública para definir una nueva contraseña usando un token de recuperación.
 */
public record ResetPasswordRequest(
        @NotBlank(message = "El token es obligatorio.")
        String token,

        @NotBlank(message = "La nueva contraseña es obligatoria.")
        @ValidPassword
        String newPassword) {

    public ResetPasswordRequest {
        token = token != null ? token.trim() : null;
    }
}
