package com.url_shortener.exception;

public class RateLimitExceededException extends RuntimeException {
    private final String clientId;
    private final int limit;

    public RateLimitExceededException(String clientId, int limit) {
        super("Rate limit exceeded for client: " + clientId +
                " (limit: " + limit + " requests/minute)");
        this.clientId = clientId;
        this.limit = limit;
    }

    public String getClientId() {
        return clientId;
    }

    public int getLimit() {
        return limit;
    }
}
