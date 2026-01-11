package com.url_shortener.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UriValidator.class)
@Documented
public @interface ValidUri {
    String message() default "URL contains invalid characters and cannot be used for redirection";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
