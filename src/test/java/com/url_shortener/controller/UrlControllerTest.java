package com.url_shortener.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.url_shortener.exception.CodeNotFoundException;
import com.url_shortener.exception.GlobalExceptionHandler;
import com.url_shortener.exception.RateLimitExceededException;
import com.url_shortener.exception.UrlExpiredException;
import com.url_shortener.model.UrlMapping;
import com.url_shortener.model.dto.CreateUrlRequest;
import com.url_shortener.service.RateLimitService;
import com.url_shortener.service.UrlService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest  // No specific controller
@Import({UrlController.class, GlobalExceptionHandler.class, UrlControllerTest.TestConfig.class})
class UrlControllerTest {

    @Configuration
    static class TestConfig {
        @Bean
        public ObjectMapper objectMapper() {
            ObjectMapper mapper = new ObjectMapper();
            mapper.registerModule(new JavaTimeModule());
            return mapper;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UrlService urlService;

    @MockitoBean
    private RateLimitService rateLimitService;

    @Test
    void createShortUrl_shouldReturn201ForNewUrl() throws Exception {
        // Given
        String longUrl = "https://example.com/test";
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);
        UrlMapping mapping = new UrlMapping("abc123", longUrl);
        mapping.setHitCount(0L);

        when(urlService.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(urlService.createShortUrl(any(CreateUrlRequest.class))).thenReturn(mapping);
        doNothing().when(rateLimitService).checkRateLimit(anyString());

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("abc123"))
                .andExpect(jsonPath("$.shortUrl").value(containsString("/r/abc123")))
                .andExpect(jsonPath("$.longUrl").value(longUrl));

        verify(urlService).createShortUrl(any(CreateUrlRequest.class));
        verify(rateLimitService).checkRateLimit(anyString());
    }

    @Test
    void createShortUrl_shouldReturn200ForExistingUrl() throws Exception {
        // Given
        String longUrl = "https://example.com/test";
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);
        UrlMapping mapping = new UrlMapping("abc123", longUrl);
        mapping.setHitCount(5L); // Already used

        when(urlService.findByLongUrl(longUrl)).thenReturn(Optional.of(mapping));
        when(urlService.createShortUrl(any(CreateUrlRequest.class))).thenReturn(mapping);
        doNothing().when(rateLimitService).checkRateLimit(anyString());

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("abc123"));
    }

    @Test
    void createShortUrl_shouldReturn400ForInvalidUrl() throws Exception {
        // Given
        CreateUrlRequest request = new CreateUrlRequest("not-a-url", null);

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.errors.longUrl").exists());
    }

    @Test
    void createShortUrl_shouldReturn400ForBlankUrl() throws Exception {
        // Given
        CreateUrlRequest request = new CreateUrlRequest("", null);

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createShortUrl_shouldReturn400ForPastExpiryDate() throws Exception {
        // Given
        Instant pastDate = Instant.now().minus(1, ChronoUnit.DAYS);
        CreateUrlRequest request = new CreateUrlRequest("https://example.com", pastDate);

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.expiresAt").exists());
    }

    @Test
    void createShortUrl_shouldReturn429WhenRateLimitExceeded() throws Exception {
        // Given
        CreateUrlRequest request = new CreateUrlRequest("https://example.com", null);
        doThrow(new RateLimitExceededException("127.0.0.1", 10))
                .when(rateLimitService).checkRateLimit(anyString());

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.title").value("Rate Limit Exceeded"));
    }

    @Test
    void redirect_shouldReturn302ForValidCode() throws Exception {
        // Given
        String code = "abc123";
        String longUrl = "https://example.com/test";

        when(urlService.resolveAndRedirect(code)).thenReturn(longUrl);

        // When/Then
        mockMvc.perform(get("/r/" + code))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", longUrl));

        verify(urlService).resolveAndRedirect(code);
    }

    @Test
    void redirect_shouldReturn404ForUnknownCode() throws Exception {
        // Given
        String code = "unknown";
        when(urlService.resolveAndRedirect(code))
                .thenThrow(new CodeNotFoundException(code));

        // When/Then
        mockMvc.perform(get("/r/" + code))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Short Code Not Found"))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    @Test
    void redirect_shouldReturn410ForExpiredUrl() throws Exception {
        // Given
        String code = "abc123";
        Instant expiredAt = Instant.now().minus(1, ChronoUnit.DAYS);

        when(urlService.resolveAndRedirect(code))
                .thenThrow(new UrlExpiredException(code, expiredAt));

        // When/Then
        mockMvc.perform(get("/r/" + code))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.title").value("URL Has Expired"))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void getUrlMetadata_shouldReturnMetadata() throws Exception {
        // Given
        String code = "abc123";
        UrlMapping mapping = new UrlMapping(code, "https://example.com");
        mapping.setHitCount(42L);

        when(urlService.getUrlByCode(code)).thenReturn(mapping);

        // When/Then
        mockMvc.perform(get("/api/urls/" + code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.longUrl").value("https://example.com"))
                .andExpect(jsonPath("$.hitCount").value(42))
                .andExpect(jsonPath("$.createdAt").exists());
    }

    @Test
    void getUrlMetadata_shouldReturn404ForUnknownCode() throws Exception {
        // Given
        String code = "unknown";
        when(urlService.getUrlByCode(code))
                .thenThrow(new CodeNotFoundException(code));

        // When/Then
        mockMvc.perform(get("/api/urls/" + code))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Short Code Not Found"));
    }

    @Test
    void createShortUrl_shouldAcceptVeryLongUrls() throws Exception {
        // Given
        String longUrl = "https://example.com/" + "a".repeat(2000);
        CreateUrlRequest request = new CreateUrlRequest(longUrl, null);
        UrlMapping mapping = new UrlMapping("abc123", longUrl);

        when(urlService.findByLongUrl(longUrl)).thenReturn(Optional.empty());
        when(urlService.createShortUrl(any(CreateUrlRequest.class))).thenReturn(mapping);
        doNothing().when(rateLimitService).checkRateLimit(anyString());

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
    }

    @Test
    void createShortUrl_shouldRejectTooLongUrls() throws Exception {
        // Given
        String tooLongUrl = "https://example.com/" + "a".repeat(2100);
        CreateUrlRequest request = new CreateUrlRequest(tooLongUrl, null);

        // When/Then
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.longUrl").exists());
    }
}