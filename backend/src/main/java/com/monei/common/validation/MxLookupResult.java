package com.monei.common.validation;

/**
 * Resultado de verificar registros DNS MX de un dominio de correo.
 */
public enum MxLookupResult {
    VALID,
    NO_MX,
    TIMEOUT_OR_ERROR
}
