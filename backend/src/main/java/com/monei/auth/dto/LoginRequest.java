package com.monei.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud de inicio de sesión con correo normalizado y contraseña.
 */
public record LoginRequest(
        @NotBlank(message = "El correo es obligatorio.")
        @Email(message = "Ingresa un correo válido.")
        String email,

        @NotBlank(message = "La contraseña es obligatoria.")
        String password) {

    public LoginRequest {
        email = email != null ? email.trim() : null;
    }
}
