package com.monei.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Valida longitud mínima de 8 caracteres y límite máximo de 72 bytes UTF-8 (BCrypt).
 */
@Documented
@Constraint(validatedBy = PasswordBytesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPassword {

    String message() default "La contraseña debe tener al menos 8 caracteres y máximo 72 bytes.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
