package com.monei.auth.dto;

import com.monei.common.validation.ValidPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Solicitud de registro de usuario.
 */
public record RegisterRequest(
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(min = 1, max = 100, message = "El nombre debe tener entre 1 y 100 caracteres.")
        String name,

        @NotBlank(message = "El correo es obligatorio.")
        @Email(message = "Ingresa un correo electrónico válido.")
        @Size(max = 255, message = "El correo no puede superar 255 caracteres.")
        String email,

        @ValidPassword
        String password) {

    public RegisterRequest {
        name = name == null ? null : name.trim();
        email = email == null ? null : email.trim();
    }
}
