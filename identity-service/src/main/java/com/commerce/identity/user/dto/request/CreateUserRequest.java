package com.commerce.identity.user.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest (
      @NotBlank @Email @Size(max = 100) String email,
      @NotBlank @Size(min = 8, max = 100) String password,
      @NotBlank @Size(max = 100) String firstName,
      @NotBlank @Size(max = 100) String lastName

) {
    @Override
    public String toString () {
        return "CreateUserRequest[email=" + email + ", firstName=" + firstName
                + ", lastName=" + lastName + "]"; // no password
    }
}
