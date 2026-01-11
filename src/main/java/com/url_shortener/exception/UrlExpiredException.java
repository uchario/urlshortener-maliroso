package com.url_shortener.exception;

import java.time.Instant;

public class UrlExpiredException extends RuntimeException {
    private final String code;
    private final Instant expiresAt;

    public UrlExpiredException(String code, Instant expiresAt) {
        super("URL has expired: " + code + " (expired at " + expiresAt + ")");
        this.code = code;
        this.expiresAt = expiresAt;
    }

    public String getCode() {
        return code;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
