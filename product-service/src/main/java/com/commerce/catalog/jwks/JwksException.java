package com.commerce.catalog.jwks;

public class JwksException extends RuntimeException {
    public JwksException(String message) {
        super(message);
    }

    public JwksException(String message, Throwable cause) {
        super(message, cause);
    }
}
