package com.url_shortener.service;

import com.url_shortener.exception.RateLimitExceededException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RateLimitService {
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final int requestsPerMinute;
    private final boolean enabled;

    public RateLimitService(
            @Value("${url-shortener.rate-limit.requests-per-minute:10}") int requestsPerMinute,
            @Value("${url-shortener.rate-limit.enabled:true}") boolean enabled) {
        this.requestsPerMinute = requestsPerMinute;
        this.enabled = enabled;
    }

    /**
     * Checks if the client has exceeded the rate limit.
     *
     * @param clientId identifier (typically IP address)
     * @throws RateLimitExceededException if rate limit exceeded
     */
    public void checkRateLimit(String clientId) {
        if (!enabled) {
            return;
        }

        Bucket bucket = buckets.computeIfAbsent(clientId, this::createBucket);

        if (!bucket.tryConsume(1)) {
            throw new RateLimitExceededException(clientId, requestsPerMinute);
        }
    }

    /**
     * Creates a new rate limit bucket for a client.
     */
    private Bucket createBucket(String clientId) {
        Bandwidth limit = Bandwidth.classic(
                requestsPerMinute,
                Refill.intervally(requestsPerMinute, Duration.ofMinutes(1))
        );
        return Bucket.builder()
                .addLimit(limit)
                .build();
    }

    /**
     * Clears rate limit for a client (useful for testing).
     */
    public void clearRateLimit(String clientId) {
        buckets.remove(clientId);
    }

    /**
     * Gets remaining tokens for a client.
     */
    public long getRemainingTokens(String clientId) {
        Bucket bucket = buckets.get(clientId);
        return bucket != null ? bucket.getAvailableTokens() : requestsPerMinute;
    }
}
