package com.commerce.identity.security.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Email is a required field")
        @Email(message = "Please enter a valid email")
        String email,

        @NotBlank(message = "Password is a required field")
        String password
) {
    @Override
    public String toString() {
        return "LoginRequest : [" + email + "]" ;
    }
}
