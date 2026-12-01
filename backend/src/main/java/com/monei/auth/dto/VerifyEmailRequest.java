package com.monei.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud para confirmar el token de verificación de correo.
 */
public record VerifyEmailRequest(
        @NotBlank(message = "El token de verificación es obligatorio.")
        String token) {
}
