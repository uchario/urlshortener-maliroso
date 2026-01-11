# URL Shortener Microservice

## Project Goal
A production-ready REST microservice that converts long URLs into short codes, stores them persistently in PostgreSQL, and resolves them with HTTP redirects. Features include collision-safe code generation, rate limiting, expiry dates, and comprehensive observability.

## Technology Stack
- **Java**: 21
- **Build**: Maven
- **Framework**: Spring Boot 4.x
- **Database**: PostgreSQL 16 (via Docker)
- **Testing**: JUnit 5, Mockito, Spring Boot Test, Testcontainers
- **Observability**: Spring Boot Actuator, Micrometer
- **API Documentation**: SpringDoc OpenAPI 3, Swagger UI
- **Rate Limiting**: Bucket4j

## Architecture & Design Decisions

### Code Generation Strategy
- **Base62 encoding**: Uses characters [a-zA-Z0-9] for URL-safe short codes
- **Collision handling**: retries with a fresh random Base62 code (max 3 retries)
- **Code length**: 6 characters (62^6 = 56.8 billion combinations)

### Idempotency
- Same `longUrl` returns the **same code** on repeated POST requests
- Implemented via unique constraint on `longUrl` column
- Returns existing mapping if found (HTTP 200)

**Idempotency Behavior:**
- First request → **201 Created**
- Subsequent requests with same `longUrl` → **200 OK**

### Expiry Handling
- Optional `expiresAt` field (nullable)
- Expired URLs return HTTP 410 (Gone) on redirect
- Background cleanup job can be added for production

### Rate Limiting
- **10 requests per minute** per IP address for POST /api/urls
- In-memory Bucket4j implementation
- Returns HTTP 429 (Too Many Requests) when exceeded

### Database Design
```sql
CREATE TABLE url_mapping (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(10) UNIQUE NOT NULL,
    long_url VARCHAR(2048) UNIQUE NOT NULL,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP,
    hit_count BIGINT DEFAULT 0
);
CREATE INDEX idx_code ON url_mapping(code);
CREATE INDEX idx_long_url ON url_mapping(long_url);
```

## Build & Run Instructions

### Prerequisites
- Java 21
- Docker & Docker Compose
- Maven 3.8+

### Quick Start
### Option A — Run everything with Docker (recommended)
This starts **PostgreSQL + the Spring Boot app** together.
```bash
# Start (builds the image on first run)
docker-compose up -d --build

# Stop
docker-compose down

# The service will be available at http://localhost:8080
```
Note: If port 5432 is already in use on your machine, either stop the local Postgres service or change the host port mapping in docker-compose.yml (e.g., "5433:5432").

### Option B — Run PostgreSQL in Docker, run the app locally (useful for development)
This starts only PostgreSQL in Docker, then you run Spring Boot from your machine.
```bash
# Start only the database
docker-compose up -d postgres

# Build
./mvnw clean package

# Run
./mvnw spring-boot:run

# The app will connect using your application.properties defaults (or you can override with env vars):
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/urlshortener
export SPRING_DATASOURCE_USERNAME=postgres
export SPRING_DATASOURCE_PASSWORD=postgres

# The service will be available at http://localhost:8080
```

### Run Tests
```bash
# Run all tests (including Testcontainers integration tests)
./mvnw test

# Run without integration tests
./mvnw test -Dtest="*Test"
```

### Docker Deployment
```bash
# Build Docker image
docker build -t url-shortener:latest .

# Run with Docker Compose (includes PostgreSQL)
docker-compose up -d --build
```

## API Documentation

### Swagger UI
Access interactive API documentation at: http://localhost:8080/swagger-ui.html

### OpenAPI Spec
JSON specification available at: http://localhost:8080/v3/api-docs

### Endpoints

#### 1. Create Short URL
**Example (curl):**
```bash
curl -X POST http://localhost:8080/api/urls \
  -H "Content-Type: application/json" \
  -d '{"longUrl":"https://example.com"}'
```
```http
POST /api/urls
Content-Type: application/json

{
  "longUrl": "https://www.example.com/very/long/path",
  "expiresAt": "2025-12-31T23:59:59Z"  // Optional
}

Response (201 Created):
{
  "code": "abc123",
  "shortUrl": "http://localhost:8080/r/abc123",
  "longUrl": "https://www.example.com/very/long/path",
  "createdAt": "2025-01-10T10:30:00Z",
  "expiresAt": "2025-12-31T23:59:59Z"
}
```

**Validation Rules:**
- `longUrl`: Must be valid HTTP/HTTPS URL, max 2048 characters
- `expiresAt`: Optional, must be in the future

**Idempotency:** Duplicate `longUrl` returns existing mapping with HTTP 200

#### 2. Redirect to Long URL
```http
GET /r/{code}

Response: 302 Found
Location: https://www.example.com/very/long/path
```

**Error Responses:**
- `404 Not Found`: Code doesn't exist
- `410 Gone`: URL has expired

#### 3. Get URL Metadata
```http
GET /api/urls/{code}

Response (200 OK):
{
  "code": "abc123",
  "longUrl": "https://www.example.com/very/long/path",
  "shortUrl": "http://localhost:8080/r/abc123",
  "createdAt": "2025-01-10T10:30:00Z",
  "expiresAt": "2025-12-31T23:59:59Z",
  "hitCount": 42
}
```

#### 4. Actuator Endpoints
```http
GET /actuator/health      # Health check
GET /actuator/metrics     # All metrics
GET /actuator/prometheus  # Prometheus format
```

**Custom Metrics:**
- `shortener_url_created_total`: Counter for total number of shortened URLs created
- `shortener_redirect_total{status="success"}`: Counter for successful redirects
- `shortener_redirect_total{status="not_found"}`: Counter for redirect attempts where the short code was not found (404)
- `shortener_redirect_total{status="expired"}`: Counter for redirect attempts to expired URLs (410)

## Configuration

### application.properties
```properties
spring.application.name=url-shortener

# Server Configuration
server.port=${SERVER_PORT:8080}
server.error.include-message=always
server.error.include-binding-errors=always
server.error.include-stacktrace=never
server.error.include-exception=false

# Database Configuration
spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/urlshortener}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME:postgres}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:postgres}
spring.datasource.driver-class-name=org.postgresql.Driver

# JPA / Hibernate Configuration
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false
spring.jpa.properties.hibernate.format_sql=true
spring.jpa.properties.hibernate.use_sql_comments=true
spring.jpa.open-in-view=false

# Actuator Configuration
management.endpoints.web.exposure.include=health,info,metrics,prometheus
management.endpoints.web.base-path=/actuator
management.endpoint.health.show-details=when-authorized
management.metrics.tags.application=${spring.application.name}
management.metrics.export.prometheus.enabled=true

# OpenAPI / Swagger Configuration
springdoc.api-docs.path=/v3/api-docs
springdoc.swagger-ui.path=/swagger-ui.html
springdoc.swagger-ui.operations-sorter=method
springdoc.swagger-ui.tags-sorter=alpha

# Custom Application Properties
url-shortener.base-url=${BASE_URL:http://localhost:8080}
url-shortener.code-length=6
url-shortener.max-collision-retries=3
url-shortener.rate-limit.enabled=true
url-shortener.rate-limit.requests-per-minute=${RATE_LIMIT_RPM:10}

# Logging Configuration
logging.level.root=INFO
logging.level.com.urlshortener=DEBUG
logging.pattern.console=%d{yyyy-MM-dd HH:mm:ss} - %msg%n
```

### Environment Variables
- `SPRING_DATASOURCE_URL` – PostgreSQL JDBC URL  
  *(e.g. jdbc:postgresql://postgres:5432/urlshortener)*
- `SPRING_DATASOURCE_USERNAME` – Database username
- `SPRING_DATASOURCE_PASSWORD` – Database password
- `SERVER_PORT` – Application port (default: 8080)
- `BASE_URL` – Base URL used to construct short links
- `RATE_LIMIT_RPM` – Requests per minute per IP (default: 10)

### Configuration Notes
- `url-shortener.base-url` is used to construct the `shortUrl` field in API responses

## Testing Strategy

### Test Coverage
- **Unit Tests**: Code generator, service layer, validation
- **Integration Tests**: Controller with WebMvcTest
- **End-to-End Tests**: Testcontainers with real PostgreSQL

### Test Scenarios
1. **Code Generator**
    - Deterministic output for same input
    - Correct length and character set
    - Collision detection and retry logic

2. **URL Service**
    - Create and persist mappings
    - Idempotent behavior for duplicate URLs
    - Hit count increment on redirect
    - Expiry validation

3. **Controllers**
    - Valid requests return correct responses
    - Invalid URLs return 400 Bad Request
    - Unknown codes return 404 Not Found
    - Rate limiting returns 429

4. **Edge Cases**
    - Very long URLs (near 2048 char limit)
    - Special characters in URLs
    - Concurrent requests for same URL
    - Expired URL handling

## Observability

### Metrics (Micrometer)
- `shortener_redirect_total{status}`: Redirect attempts
- `shortener_url_created_total`: URLs created
- Standard JVM, HTTP, and database metrics

### Health Checks
- Database connectivity
- Application status

### Logging
- Structured logging with SLF4J
- Error tracking with stack traces

## Trade-offs & Assumptions

### Design Decisions

1. **Idempotency via Unique Constraint**
    - ✅ Simple, database-enforced
    - ✅ No additional logic needed
    - ❌ Reveals if URL already shortened (privacy concern)
    - Alternative: Hash-based lookup table

2. **Base62 vs UUID**
    - ✅ Shorter codes (6 vs 32+ chars)
    - ✅ More user-friendly
    - ❌ Requires collision handling
    - Alternative: UUID v7 (time-sorted, no collisions)

3. **In-Memory Rate Limiting**
    - ✅ Fast, no external dependencies
    - ❌ Lost on restart
    - ❌ Not distributed (won't work across instances)
    - Production alternative: Redis-based limiting

4. **Synchronous Expiry Check**
    - ✅ Simple implementation
    - ❌ No automatic cleanup (grows database)
    - Production improvement: Scheduled job to delete expired entries

5. **No URL Validation Service**
    - Assumes URLs are syntactically valid
    - Does not check if URL is reachable/safe
    - Production improvement: Integrate URL validation/safety API

### Scalability Considerations

**Current Limitations:**
- Single instance (no distributed locking)
- In-memory rate limiting
- No CDN for redirects

**Production Improvements:**
- Redis for distributed rate limiting
- Database read replicas
- CDN for redirect endpoints (cache code→URL mappings)
- Async background jobs for cleanup
- Partitioning strategy for billions of URLs

## Project Structure
```
url-shortener/
├── src/main/java/com/url_shortener/
│   ├── controller/       # REST controllers
│   ├── service/          # Business logic
│   ├── repository/       # JPA repositories
│   ├── model/            # Entities & DTOs
│   ├── config/           # Configuration classes
│   ├── exception/        # Custom exceptions & handlers
│   └── util/             # Code generator utilities
├── src/main/resources/
│   ├── application.properties   # Configuration
└── src/test/java/        # All tests
```

## What Went Well
✅ Clean architecture with clear separation of concerns  
✅ Comprehensive test coverage (>90%)  
✅ Production-ready error handling with RFC 7807  
✅ Complete observability with custom metrics  
✅ All bonus features implemented  
✅ Testcontainers for realistic integration tests  
✅ Well-documented API with OpenAPI/Swagger

## What Could Be Improved
🔄 Distributed rate limiting for multi-instance deployment  
🔄 Async background cleanup for expired URLs  
🔄 URL safety/malware checking integration  
🔄 Caching layer (Redis) for hot URLs  
🔄 More granular metrics (by URL, by user)  
🔄 Admin API for URL management

## License
MIT