package com.monei.auth;

/**
 * Evento de dominio publicado dentro de la transacción cuando un usuario verifica su correo.
 */
public record UserVerifiedEvent(Long userId, String email) {
}
