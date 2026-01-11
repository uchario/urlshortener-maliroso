package com.url_shortener.model.dto;

import com.url_shortener.validation.ValidUri;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CreateUrlRequest(
        @NotBlank(message = "Long URL is required")
        @Size(max = 2048, message = "URL must not exceed 2048 characters")
        @Pattern(
                regexp = "^https?://[^\\s]*$",
                message = "URL must start with http:// or https:// and contain no whitespace"
        )
        @ValidUri
        String longUrl,

        @Future(message = "Expiry date must be in the future")
        Instant expiresAt
) {
        public CreateUrlRequest {
                // Compact constructor for validation and normalization
                if (longUrl != null) {
                        longUrl = longUrl.trim();
                }
        }
}
