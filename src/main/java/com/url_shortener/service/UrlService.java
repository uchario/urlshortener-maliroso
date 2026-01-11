package com.url_shortener.service;

import com.url_shortener.exception.CodeGenerationException;
import com.url_shortener.exception.CodeNotFoundException;
import com.url_shortener.exception.UrlExpiredException;
import com.url_shortener.model.UrlMapping;
import com.url_shortener.model.dto.CreateUrlRequest;
import com.url_shortener.repository.UrlMappingRepository;
import com.url_shortener.util.CodeGenerator;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class UrlService {

    private static final Logger log = LoggerFactory.getLogger(UrlService.class);

    private final UrlMappingRepository repository;
    private final CodeGenerator codeGenerator;
    private final int codeLength;
    private final int maxRetries;

    private final Counter urlCreatedCounter;
    private final Counter redirectCounter;
    private final Counter redirectNotFoundCounter;
    private final Counter redirectExpiredCounter;

    public UrlService(
            UrlMappingRepository repository,
            CodeGenerator codeGenerator,
            MeterRegistry meterRegistry,
            @Value("${url-shortener.code-length:6}") int codeLength,
            @Value("${url-shortener.max-collision-retries:3}") int maxRetries) {
        this.repository = repository;
        this.codeGenerator = codeGenerator;
        this.codeLength = codeLength;
        this.maxRetries = maxRetries;

        // Initialize custom metrics
        this.urlCreatedCounter = Counter.builder("shortener_url_created_total")
                .description("Total number of URLs created")
                .register(meterRegistry);

        this.redirectCounter = Counter.builder("shortener_redirect_total")
                .description("Total number of redirect attempts")
                .tag("status", "success")
                .register(meterRegistry);

        this.redirectNotFoundCounter = Counter.builder("shortener_redirect_total")
                .description("Total number of redirect attempts")
                .tag("status", "not_found")
                .register(meterRegistry);

        this.redirectExpiredCounter = Counter.builder("shortener_redirect_total")
                .description("Total number of redirect attempts")
                .tag("status", "expired")
                .register(meterRegistry);
    }

    /**
     * Creates a new short URL or returns existing one (idempotent).
     *
     * @param request the URL creation request
     * @return the created or existing URL mapping
     */
    @Transactional
    public UrlMapping createShortUrl(CreateUrlRequest request) {
        String longUrl = request.longUrl();

        Optional<UrlMapping> existing = repository.findByLongUrl(longUrl);
        if (existing.isPresent()) {
            log.debug("Returning existing mapping for URL: {}", longUrl);
            return existing.get();           // ← reuse case
        }

        UrlMapping newMapping = createNewMappingWithRetry(longUrl, request.expiresAt());
        urlCreatedCounter.increment();
        log.info("Created new mapping: {} -> {}", newMapping.getCode(), longUrl);

        // You can even set a transient flag if you want
        // newMapping.setNewlyCreated(true);  // ← optional

        return newMapping;
    }

    /**
     * Creates a new URL mapping with collision handling.
     * Note: We catch DataIntegrityViolationException and retry within the same transaction.
     * This works because we generate a new code each time, so the next attempt should succeed.
     */
    private UrlMapping createNewMappingWithRetry(String longUrl, java.time.Instant expiresAt) {
        String code = codeGenerator.generateCode(longUrl, codeLength);

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                UrlMapping mapping = new UrlMapping(code, longUrl, expiresAt);
                return repository.saveAndFlush(mapping); // flush to surface constraint violations now
            } catch (DataIntegrityViolationException e) {

                // If we still have retries, assume collision and retry with a fresh random code
                if (attempt < maxRetries) {
                    log.warn("Potential code collision for '{}', retry {}/{}",
                            code, attempt + 1, maxRetries + 1);
                    code = codeGenerator.generateRandomCode(codeLength);
                    continue;
                }

                // Exhausted retries
                throw new CodeGenerationException(
                        "Failed to generate unique code after " + (maxRetries + 1) + " attempts"
                );
            }
        }

        throw new CodeGenerationException("Code generation failed unexpectedly");
    }

    /**
     * Retrieves URL mapping by code.
     *
     * @param code the short code
     * @return the URL mapping
     * @throws CodeNotFoundException if code doesn't exist
     */
    @Transactional(readOnly = true)
    public UrlMapping getUrlByCode(String code) {
        return repository.findByCode(code)
                .orElseThrow(() -> {
                    log.warn("Code not found: {}", code);
                    redirectNotFoundCounter.increment();
                    return new CodeNotFoundException(code);
                });
    }

    /**
     * Resolves a short code to its long URL and increments hit count.
     *
     * @param code the short code
     * @return the long URL
     * @throws CodeNotFoundException if code doesn't exist
     * @throws UrlExpiredException if URL has expired
     */
    @Transactional
    public String resolveAndRedirect(String code) {
        UrlMapping mapping = getUrlByCode(code);

        // Check expiry
        if (mapping.isExpired()) {
            log.warn("Attempted to access expired URL: {}", code);
            redirectExpiredCounter.increment();
            throw new UrlExpiredException(code, mapping.getExpiresAt());
        }

        // Increment hit count
        repository.incrementHitCount(code);
        redirectCounter.increment();

        log.debug("Redirecting {} to {}", code, mapping.getLongUrl());
        return mapping.getLongUrl();
    }

    @Transactional(readOnly = true)
    public Optional<UrlMapping> findByLongUrl(String longUrl) {
        return repository.findByLongUrl(longUrl);
    }
}