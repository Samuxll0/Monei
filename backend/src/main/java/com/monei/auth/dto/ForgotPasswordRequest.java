package com.monei.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud pública de enlace para restablecer contraseña.
 */
public record ForgotPasswordRequest(
        @NotBlank(message = "El correo es obligatorio.")
        @Email(message = "Ingresa un correo válido.")
        String email) {

    public ForgotPasswordRequest {
        email = email != null ? email.trim() : null;
    }
}
