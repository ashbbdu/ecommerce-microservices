package com.commerce.identity.security.refresh;

public class InvalidRefreshTokenException extends RuntimeException{
    public InvalidRefreshTokenException (String message) {
        super(message);
    }
}
