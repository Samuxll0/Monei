package com.monei.auth.dto;

import com.monei.users.UserStatus;

/**
 * Datos públicos devueltos al registrar un usuario (nunca expone el hash de contraseña).
 */
public record RegisterResponse(Long id, String name, String email, UserStatus status) {
}
