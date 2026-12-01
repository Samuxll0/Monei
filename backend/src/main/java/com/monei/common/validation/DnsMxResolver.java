package com.monei.common.validation;

/**
 * Puerto para consultar registros MX de un dominio de correo.
 */
public interface DnsMxResolver {

    MxLookupResult hasMxRecords(String domain);
}
