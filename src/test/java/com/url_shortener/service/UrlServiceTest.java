package com.url_shortener.service;

import com.url_shortener.exception.CodeGenerationException;
import com.url_shortener.exception.CodeNotFoundException;
import com.url_shortener.exception.UrlExpiredException;
import com.url_shortener.model.UrlMapping;
import com.url_shortener.model.dto.CreateUrlRequest;
import com.url_shortener.repository.UrlMappingRepository;
import com.url_shortener.util.CodeGenerator;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UrlServiceTest {
    @Mock
    private UrlMappingRepository repository;

    @Mock
    private CodeGenerator codeGenerator;

    private UrlService urlService;

    @BeforeEach
    void setUp() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        urlService = new UrlService(repository, codeGenerator, meterRegistry, 6, 3);
    }

    @Test
    void createShortUrl_shouldCreateNewMapping() {
        // Given
        String longUrl = "https://example.com/test";
        String code = "abc123";
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

        when(repository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(codeGenerator.generateCode(longUrl, 6)).thenReturn(code);
        when(repository.saveAndFlush(any(UrlMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        // When
        UrlMapping result = urlService.createShortUrl(request);

        // Then
        assertThat(result.getCode()).isEqualTo(code);
        assertThat(result.getLongUrl()).isEqualTo(longUrl);
        assertThat(result.getCreatedAt()).isNotNull();

        verify(repository).findByLongUrl(longUrl);
        verify(repository).saveAndFlush(any(UrlMapping.class));
    }

    @Test
    void createShortUrl_shouldReturnExistingMappingForSameUrl() {
        // Given
        String longUrl = "https://example.com/test";
        UrlMapping existing = new UrlMapping("abc123", longUrl);
        existing.setHitCount(5L);
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

        when(repository.findByLongUrl(longUrl)).thenReturn(Optional.of(existing));

        // When
        UrlMapping result = urlService.createShortUrl(request);

        // Then
        assertThat(result).isSameAs(existing);
        verify(repository).findByLongUrl(longUrl);
        verify(repository, never()).save(any());
    }

    @Test
    void createShortUrl_shouldHandleCollisions() {
        // Given
        String longUrl = "https://example.com/test";
        String initialCode = "abc123";
        String resolvedCode = "abc456";
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

        when(repository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(codeGenerator.generateCode(longUrl, 6)).thenReturn(initialCode);
        when(codeGenerator.generateRandomCode(6)).thenReturn(resolvedCode);

        // First save fails (collision), second succeeds
        when(repository.saveAndFlush(any(UrlMapping.class)))
                .thenThrow(new DataIntegrityViolationException("any"))
                .thenAnswer(inv -> inv.getArgument(0));

        // When
        UrlMapping result = urlService.createShortUrl(request);

        // Then
        assertThat(result.getCode()).isEqualTo(resolvedCode);
        verify(repository, times(2)).saveAndFlush(any(UrlMapping.class));
        verify(codeGenerator).generateRandomCode(6);
    }

    @Test
    void createShortUrl_shouldThrowExceptionAfterMaxRetries() {
        // Given
        String longUrl = "https://example.com/test";
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

        when(repository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(codeGenerator.generateCode(anyString(), anyInt())).thenReturn("abc123");
        when(codeGenerator.generateRandomCode(anyInt()))
                .thenReturn("abc456", "abc789", "abc999");

        // All attempts fail with duplicate key
        when(repository.saveAndFlush(any(UrlMapping.class)))
                .thenThrow(new DataIntegrityViolationException("any"));

        // When/Then
        assertThatThrownBy(() -> urlService.createShortUrl(request))
                .isInstanceOf(CodeGenerationException.class)
                .hasMessageContaining("Failed to generate unique code after 4 attempts");

        verify(repository, times(4)).saveAndFlush(any(UrlMapping.class)); // initial + 3 retries
    }

    @Test
    void createShortUrl_shouldSetExpiryDate() {
        // Given
        String longUrl = "https://example.com/test";
        Instant expiresAt = Instant.now().plus(30, ChronoUnit.DAYS);
        CreateUrlRequest request = new CreateUrlRequest(longUrl, expiresAt);

        when(repository.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(codeGenerator.generateCode(anyString(), anyInt())).thenReturn("abc123");
        when(repository.saveAndFlush(any(UrlMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        // When
        UrlMapping result = urlService.createShortUrl(request);

        // Then
        assertThat(result.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void getUrlByCode_shouldReturnMapping() {
        // Given
        String code = "abc123";
        UrlMapping mapping = new UrlMapping(code, "https://example.com");

        when(repository.findByCode(code)).thenReturn(Optional.of(mapping));

        // When
        UrlMapping result = urlService.getUrlByCode(code);

        // Then
        assertThat(result).isSameAs(mapping);
        verify(repository).findByCode(code);
    }

    @Test
    void getUrlByCode_shouldThrowExceptionWhenNotFound() {
        // Given
        String code = "nonexistent";
        when(repository.findByCode(code)).thenReturn(Optional.empty());

        // When/Then
        assertThatThrownBy(() -> urlService.getUrlByCode(code))
                .isInstanceOf(CodeNotFoundException.class)
                .hasMessageContaining(code);
    }

    @Test
    void resolveAndRedirect_shouldIncrementHitCount() {
        // Given
        String code = "abc123";
        String longUrl = "https://example.com";
        UrlMapping mapping = new UrlMapping(code, longUrl);

        when(repository.findByCode(code)).thenReturn(Optional.of(mapping));
        when(repository.incrementHitCount(code)).thenReturn(1);

        // When
        String result = urlService.resolveAndRedirect(code);

        // Then
        assertThat(result).isEqualTo(longUrl);
        verify(repository).incrementHitCount(code);
    }

    @Test
    void resolveAndRedirect_shouldThrowExceptionForExpiredUrl() {
        // Given
        String code = "abc123";
        Instant pastDate = Instant.now().minus(1, ChronoUnit.DAYS);
        UrlMapping mapping = new UrlMapping(code, "https://example.com", pastDate);

        when(repository.findByCode(code)).thenReturn(Optional.of(mapping));

        // When/Then
        assertThatThrownBy(() -> urlService.resolveAndRedirect(code))
                .isInstanceOf(UrlExpiredException.class)
                .hasMessageContaining(code);

        verify(repository, never()).incrementHitCount(anyString());
    }

    @Test
    void resolveAndRedirect_shouldWorkForNonExpiredUrl() {
        // Given
        String code = "abc123";
        Instant futureDate = Instant.now().plus(30, ChronoUnit.DAYS);
        UrlMapping mapping = new UrlMapping(code, "https://example.com", futureDate);

        when(repository.findByCode(code)).thenReturn(Optional.of(mapping));
        when(repository.incrementHitCount(code)).thenReturn(1);

        // When
        String result = urlService.resolveAndRedirect(code);

        // Then
        assertThat(result).isEqualTo(mapping.getLongUrl());
        verify(repository).incrementHitCount(code);
    }
}
