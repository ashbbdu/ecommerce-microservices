package com.commerce.order.jwks;

public class JwksException extends RuntimeException {
    public JwksException (String message) {
        super(message);
    }

    public JwksException (String message , Throwable cause) {
        super(message , cause);
    }
}
