package com.monei.auth;

/**
 * Principal autenticado extraído del access token JWT en la petición actual.
 */
public record AuthenticatedUser(Long userId, String email, String familyId) {

    public AuthenticatedUser(Long userId, String email) {
        this(userId, email, null);
    }
}
