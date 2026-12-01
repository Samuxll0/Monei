package com.monei.users.dto;

import com.monei.common.validation.ValidPassword;
import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud autenticada para cambiar la contraseña actual del usuario.
 */
public record ChangePasswordRequest(
        @NotBlank(message = "La contraseña actual es obligatoria.")
        String currentPassword,

        @NotBlank(message = "La nueva contraseña es obligatoria.")
        @ValidPassword
        String newPassword) {
}
