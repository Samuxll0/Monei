package com.monei.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Solicitud autenticada para actualizar el nombre visible del usuario.
 */
public record UpdateProfileRequest(
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(min = 1, max = 100, message = "El nombre debe tener entre 1 y 100 caracteres.")
        String name) {

    public UpdateProfileRequest {
        name = name != null ? name.trim() : null;
    }
}
