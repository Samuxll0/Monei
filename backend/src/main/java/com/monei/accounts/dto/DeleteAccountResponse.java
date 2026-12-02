package com.monei.accounts.dto;

/**
 * Respuesta cuando una cuenta con movimientos se archiva en lugar de eliminarse.
 */
public record DeleteAccountResponse(boolean archived) {
}
