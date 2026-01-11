package com.url_shortener.controller;

import com.url_shortener.exception.InvalidUrlException;
import com.url_shortener.model.UrlMapping;
import com.url_shortener.model.dto.CreateUrlRequest;
import com.url_shortener.model.dto.UrlResponse;
import com.url_shortener.service.RateLimitService;
import com.url_shortener.service.UrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;

@RestController
@Tag(name = "URL Shortener", description = "API for creating and managing short URLs")
public class UrlController {
    private final UrlService urlService;
    private final RateLimitService rateLimitService;
    private final String baseUrl;

    public UrlController(
            UrlService urlService,
            RateLimitService rateLimitService,
            @Value("${url-shortener.base-url}") String baseUrl) {
        this.urlService = urlService;
        this.rateLimitService = rateLimitService;
        this.baseUrl = baseUrl;
    }

    @PostMapping("/api/urls")
    @Operation(summary = "Create a short URL",
            description = "Creates a new short URL or returns existing one if URL already shortened")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Short URL created"),
            @ApiResponse(responseCode = "200", description = "Existing short URL returned"),
            @ApiResponse(responseCode = "400", description = "Invalid request"),
            @ApiResponse(responseCode = "429", description = "Rate limit exceeded")
    })
    public ResponseEntity<UrlResponse> createShortUrl(
            @Valid @RequestBody CreateUrlRequest request,
            HttpServletRequest httpRequest) {

        rateLimitService.checkRateLimit(getClientIp(httpRequest));

        boolean existedBefore = urlService.findByLongUrl(request.longUrl()).isPresent();

        UrlMapping mapping = urlService.createShortUrl(request);
        UrlResponse response = UrlResponse.fromEntity(mapping, baseUrl);

        return ResponseEntity
                .status(existedBefore ? HttpStatus.OK : HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping("/r/{code}")
    @Operation(summary = "Redirect to long URL",
            description = "Redirects to the original long URL associated with the short code")
    @ApiResponses({
            @ApiResponse(responseCode = "302", description = "Redirect to long URL"),
            @ApiResponse(responseCode = "404", description = "Code not found"),
            @ApiResponse(responseCode = "410", description = "URL has expired")
    })
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        String longUrl = urlService.resolveAndRedirect(code);

        try {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(longUrl))
                    .build();
        } catch (IllegalArgumentException e) {
            // Invalid URL - the stored URL cannot be used for redirection
            throw new InvalidUrlException(
                    longUrl,
                    e.getMessage() != null ? e.getMessage() : "Invalid URI syntax"
            );
        }
    }

    @GetMapping("/api/urls/{code}")
    @Operation(summary = "Get URL metadata",
            description = "Retrieves metadata for a short URL including hit count")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Metadata retrieved"),
            @ApiResponse(responseCode = "404", description = "Code not found")
    })
    public ResponseEntity<UrlResponse> getUrlMetadata(@PathVariable String code) {
        UrlMapping mapping = urlService.getUrlByCode(code);
        UrlResponse response = UrlResponse.fromEntity(mapping, baseUrl);
        return ResponseEntity.ok(response);
    }

    /**
     * Extracts client IP from request, considering proxy headers.
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty()) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty()) {
            ip = request.getRemoteAddr();
        }
        // Take first IP if multiple (proxy chain)
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip != null ? ip : "unknown";
    }
}