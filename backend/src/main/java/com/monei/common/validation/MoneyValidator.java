package com.monei.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;

/**
 * Validador de {@link Money}: rechaza nulos, <= 0, más de 2 decimales sin redondear en silencio
 * y valores iguales o mayores a 1.000.000.000.000.
 */
public class MoneyValidator implements ConstraintValidator<Money, BigDecimal> {

    public static final BigDecimal MAX_EXCLUSIVE = new BigDecimal("1000000000000");

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        if (value == null) {
            return fail(context, "El monto es obligatorio.");
        }
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            return fail(context, "El monto debe ser mayor a 0.");
        }
        if (value.scale() > 2) {
            return fail(context, "El monto admite máximo 2 decimales.");
        }
        if (value.compareTo(MAX_EXCLUSIVE) >= 0) {
            return fail(context, "El monto debe ser menor a 1.000.000.000.000.");
        }
        return true;
    }

    private static boolean fail(ConstraintValidatorContext context, String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
