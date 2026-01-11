package com.url_shortener.exception;

public class CodeNotFoundException extends RuntimeException {
    private final String code;

    public CodeNotFoundException(String code) {
        super("Short code not found: " + code);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
