package com.monei.auth.dto;

/**
 * Respuesta pública al iniciar o renovar sesión; el refresh token viaja en cookie httpOnly.
 */
public record AccessTokenResponse(String accessToken) {
}
