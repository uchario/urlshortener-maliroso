package com.url_shortener.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {
    @Bean
    public OpenAPI customOpenAPI(@Value("${url-shortener.base-url}") String baseUrl) {
        return new OpenAPI()
                .info(new Info()
                        .title("URL Shortener API")
                        .version("1.0.0")
                        .description("""
                            A RESTful microservice for URL shortening with features including:
                            - Short code generation with collision handling
                            - Idempotent URL creation
                            - URL expiry dates
                            - Hit count tracking
                            - Rate limiting
                            - Comprehensive observability
                            """)
                        .contact(new Contact()
                                .name("URL Shortener Team")
                                .email("support@urlshortener.com"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")))
                .servers(List.of(
                        new Server()
                                .url(baseUrl)
                                .description("Main server")
                ));
    }
}