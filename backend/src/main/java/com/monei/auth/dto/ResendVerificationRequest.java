package com.monei.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud para reenviar el enlace de verificación de correo.
 */
public record ResendVerificationRequest(
        @NotBlank(message = "El correo es obligatorio.")
        @Email(message = "Ingresa un correo electrónico válido.")
        String email) {

    public ResendVerificationRequest {
        email = email == null ? null : email.trim();
    }
}
