package com.commerce.identity.user.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest (
    @Email(message = "Please enter a valid email")
    @Size(max = 100 , message = "Email must not exceed 100 characters")
    @NotBlank(message = "Email is a required field")
    String email,

    @NotBlank(message = "Password is a required field")
    @Size(min = 8, max = 255 , message = "Password must be between 8 and 255 characters")
    String password,

    @NotBlank(message = "First Name is a required field")
    @Size(max = 100 , message = "First Name must not exceed 100 characters")
    String firstName,

    @NotBlank(message = "Last Name is a required field")
    @Size(max = 100 , message = "Last Name must not exceed 100 characters")
    String lastName
) {
    @Override
    public String toString() {
        return "CreateUserRequest[email=" + email + ", firstName=" + firstName
                + ", lastName=" + lastName + "]"; // no password , will test when endpoint will be live
    }
}
