package com.monei.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Valida montos monetarios positivos, con máximo 2 decimales y menores a un billón (1.000.000.000.000).
 */
@Documented
@Constraint(validatedBy = MoneyValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface Money {

    String message() default "El monto debe ser mayor a 0, tener máximo 2 decimales y ser menor a 1.000.000.000.000.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
