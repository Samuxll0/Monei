package com.monei.users;

/**
 * Datos seguros del usuario autenticado (sin hash de contraseña).
 */
public record UserMeResponse(
        Long id,
        String name,
        String email,
        UserStatus status) {

    public static UserMeResponse from(User user) {
        return new UserMeResponse(user.getId(), user.getName(), user.getEmail(), user.getStatus());
    }
}
