package com.url_shortener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.url_shortener.model.dto.CreateUrlRequest;
import com.url_shortener.model.dto.UrlResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Instant;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIf("dockerAvailable")
@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Testcontainers
class UrlShortenerIntegrationTest {
	static boolean dockerAvailable() {
		try {
			return DockerClientFactory.instance().isDockerAvailable();
		} catch (Exception e) {
			return false;
		}
	}

	@Container
	static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
			.withDatabaseName("testdb")
			.withUsername("test")
			.withPassword("test");

	@DynamicPropertySource
	static void configureProperties(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("url-shortener.rate-limit.enabled", () -> "false"); // Disable for tests
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void endToEndWorkflow_shouldCreateAndResolveUrl() throws Exception {
		// Create short URL with unique URL
		String longUrl = "https://example.com/test/page/unique" + System.currentTimeMillis();
		CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

		MvcResult createResult = mockMvc.perform(post("/api/urls")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(request)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").exists())
				.andExpect(jsonPath("$.longUrl").value(longUrl))
				.andReturn();

		UrlResponse response = objectMapper.readValue(
				createResult.getResponse().getContentAsString(),
				UrlResponse.class);

		String code = response.code();
		assertThat(code).hasSize(6);

		// Redirect to long URL
		mockMvc.perform(get("/r/" + code))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", longUrl));

		// Get metadata (hit count should be 1)
		mockMvc.perform(get("/api/urls/" + code))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hitCount").value(1));

		// Redirect again (hit count should increment)
		mockMvc.perform(get("/r/" + code))
				.andExpect(status().isFound());

		mockMvc.perform(get("/api/urls/" + code))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hitCount").value(2));
	}

	@Test
	void idempotency_shouldReturnSameCodeForSameUrl() throws Exception {
		String longUrl = "https://example.com/idempotent/test" + System.currentTimeMillis();
		CreateUrlRequest request = new CreateUrlRequest(longUrl, null);

		// First request
		MvcResult result1 = mockMvc.perform(post("/api/urls")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(request)))
				.andExpect(status().isCreated())
				.andReturn();

		UrlResponse response1 = objectMapper.readValue(
				result1.getResponse().getContentAsString(),
				UrlResponse.class);

		// Second request with same URL
		MvcResult result2 = mockMvc.perform(post("/api/urls")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(request)))
				.andExpect(status().isOk()) // 200, not 201
				.andReturn();

		UrlResponse response2 = objectMapper.readValue(
				result2.getResponse().getContentAsString(),
				UrlResponse.class);

		// Should return same code
		assertThat(response1.code()).isEqualTo(response2.code());
	}

	@Test
	void expiry_shouldReturnGoneForExpiredUrl() throws Exception {
		// Create URL that expires in 1 second
		String longUrl = "https://example.com/expiring" + System.currentTimeMillis();
		Instant expiresAt = Instant.now().plusSeconds(1);
		CreateUrlRequest request = new CreateUrlRequest(longUrl, expiresAt);

		MvcResult result = mockMvc.perform(post("/api/urls")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(request)))
				.andExpect(status().isCreated())
				.andReturn();

		UrlResponse response = objectMapper.readValue(
				result.getResponse().getContentAsString(),
				UrlResponse.class);

		// Wait for URL to expire
		Thread.sleep(1500);

		// Attempt to redirect should return 410 Gone
		mockMvc.perform(get("/r/" + response.code()))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.title").value("URL Has Expired"));
	}

	@Test
	void validation_shouldRejectInvalidUrls() throws Exception {
		// Test various invalid URLs
		String[] invalidUrls = {
				"not-a-url",
				"ftp://example.com", // not http/https
				"",
				"   "
		};

		for (String invalidUrl : invalidUrls) {
			CreateUrlRequest request = new CreateUrlRequest(invalidUrl, null);

			mockMvc.perform(post("/api/urls")
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(request)))
					.andExpect(status().isBadRequest());
		}
	}

	@Test
	void notFound_shouldReturn404ForNonexistentCode() throws Exception {
		mockMvc.perform(get("/r/nonexist"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Short Code Not Found"));

		mockMvc.perform(get("/api/urls/nonexist"))
				.andExpect(status().isNotFound());
	}

	@Test
	void actuator_shouldBeAccessible() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));

		mockMvc.perform(get("/actuator/metrics"))
				.andExpect(status().isOk());
	}
}