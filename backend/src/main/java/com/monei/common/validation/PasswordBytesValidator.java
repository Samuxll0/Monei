package com.monei.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

/**
 * Validador de longitud de contraseña compatible con el límite de 72 bytes de BCrypt.
 */
public class PasswordBytesValidator implements ConstraintValidator<ValidPassword, String> {

    private static final int MIN_CHARS = 8;
    private static final int MAX_BYTES = 72;

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return false;
        }
        if (value.length() < MIN_CHARS) {
            replaceMessage(context, "La contraseña debe tener al menos 8 caracteres.");
            return false;
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            replaceMessage(context, "La contraseña no puede superar los 72 bytes.");
            return false;
        }
        return true;
    }

    private void replaceMessage(ConstraintValidatorContext context, String message) {
        if (context != null) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        }
    }
}
