package com.url_shortener.service;

import com.url_shortener.exception.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

public class RateLimitServiceTest {
    private RateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        rateLimitService = new RateLimitService(5, true);
    }

    @Test
    void checkRateLimit_shouldAllowWithinLimit() {
        String clientId = "192.168.1.1";

        // Should allow 5 requests
        for (int i = 0; i < 5; i++) {
            assertThatCode(() -> rateLimitService.checkRateLimit(clientId))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void checkRateLimit_shouldBlockWhenLimitExceeded() {
        String clientId = "192.168.1.2";

        // Use up the limit
        for (int i = 0; i < 5; i++) {
            rateLimitService.checkRateLimit(clientId);
        }

        // Next request should be blocked
        assertThatThrownBy(() -> rateLimitService.checkRateLimit(clientId))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining(clientId);
    }

    @Test
    void checkRateLimit_shouldTrackSeparateClients() {
        String client1 = "192.168.1.1";
        String client2 = "192.168.1.2";

        // Use up limit for client1
        for (int i = 0; i < 5; i++) {
            rateLimitService.checkRateLimit(client1);
        }

        // Client2 should still be allowed
        assertThatCode(() -> rateLimitService.checkRateLimit(client2))
                .doesNotThrowAnyException();
    }

    @Test
    void clearRateLimit_shouldResetClient() {
        String clientId = "192.168.1.1";

        // Use up the limit
        for (int i = 0; i < 5; i++) {
            rateLimitService.checkRateLimit(clientId);
        }

        // Clear rate limit
        rateLimitService.clearRateLimit(clientId);

        // Should be allowed again
        assertThatCode(() -> rateLimitService.checkRateLimit(clientId))
                .doesNotThrowAnyException();
    }

    @Test
    void getRemainingTokens_shouldReturnCorrectCount() {
        String clientId = "192.168.1.1";

        // Initially should have full limit
        assertThat(rateLimitService.getRemainingTokens(clientId)).isEqualTo(5);

        // After one request
        rateLimitService.checkRateLimit(clientId);
        assertThat(rateLimitService.getRemainingTokens(clientId)).isEqualTo(4);

        // After three more
        for (int i = 0; i < 3; i++) {
            rateLimitService.checkRateLimit(clientId);
        }
        assertThat(rateLimitService.getRemainingTokens(clientId)).isEqualTo(1);
    }

    @Test
    void checkRateLimit_shouldNotBlockWhenDisabled() {
        RateLimitService disabledService = new RateLimitService(5, false);
        String clientId = "192.168.1.1";

        // Should allow unlimited requests
        for (int i = 0; i < 100; i++) {
            assertThatCode(() -> disabledService.checkRateLimit(clientId))
                    .doesNotThrowAnyException();
        }
    }
}
