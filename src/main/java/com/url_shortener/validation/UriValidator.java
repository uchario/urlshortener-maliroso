package com.url_shortener.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.net.URI;
import java.net.URISyntaxException;

public class UriValidator implements ConstraintValidator<ValidUri, String> {
    @Override
    public void initialize(ValidUri constraintAnnotation) {
        // No initialization needed
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true; // Let @NotBlank handle null/blank validation
        }

        try {
            new URI(value);
            return true;
        } catch (URISyntaxException e) {
            // Customize error message with specific issue
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                    "URL contains invalid characters at position " + e.getIndex() +
                            ": " + e.getReason()
            ).addConstraintViolation();
            return false;
        }
    }
}
