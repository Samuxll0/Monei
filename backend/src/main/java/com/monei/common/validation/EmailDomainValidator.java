package com.monei.common.validation;

import com.monei.common.error.ApiException;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Valida sintaxis, dominios desechables y registros MX de un correo normalizado.
 */
@Component
public class EmailDomainValidator {

    private static final Pattern SIMPLE_EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");

    private final DisposableDomainChecker disposableDomainChecker;
    private final DnsMxResolver dnsMxResolver;

    public EmailDomainValidator(DisposableDomainChecker disposableDomainChecker, DnsMxResolver dnsMxResolver) {
        this.disposableDomainChecker = disposableDomainChecker;
        this.dnsMxResolver = dnsMxResolver;
    }

    public void validate(String normalizedEmail) {
        if (normalizedEmail == null || !SIMPLE_EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMAIL_DOMAIN_INVALID",
                    "Ingresa un correo electrónico con formato válido.");
        }

        String domain = normalizedEmail.substring(normalizedEmail.indexOf('@') + 1);
        if (disposableDomainChecker.isDisposable(domain)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMAIL_DOMAIN_INVALID",
                    "No se permiten correos temporales o desechables. Usa tu correo real.");
        }

        if (dnsMxResolver.hasMxRecords(domain) == MxLookupResult.NO_MX) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMAIL_DOMAIN_INVALID",
                    "El dominio del correo no puede recibir mensajes. Revisa si está bien escrito.");
        }
    }
}
