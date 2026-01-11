package com.url_shortener.model.dto;

import com.url_shortener.model.UrlMapping;

import java.time.Instant;

public record UrlResponse(
        String code,
        String shortUrl,
        String longUrl,
        Instant createdAt,
        Instant expiresAt,
        Long hitCount
) {
    public static UrlResponse fromEntity(UrlMapping mapping, String baseUrl) {
        return new UrlResponse(
                mapping.getCode(),
                baseUrl + "/r/" + mapping.getCode(),
                mapping.getLongUrl(),
                mapping.getCreatedAt(),
                mapping.getExpiresAt(),
                mapping.getHitCount()
        );
    }

    // Constructor without hitCount for creation response
    public UrlResponse(String code, String shortUrl, String longUrl,
                       Instant createdAt, Instant expiresAt) {
        this(code, shortUrl, longUrl, createdAt, expiresAt, null);
    }
}
