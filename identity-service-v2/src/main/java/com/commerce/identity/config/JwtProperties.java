package com.commerce.identity.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@ConfigurationProperties(prefix = "jwt")
@Validated // triggers Jakarta validation at startup
public record JwtProperties (
//    @NotBlank @Size(min = 32) String secret,
    @NotBlank String privateKeyPath,
    @NotBlank String publicKeyPath,
    @NotBlank String kid, // ← NEW: key identifier
    @NotNull  Duration expiration,
    @NotBlank String issuer,
    @NotNull Duration refreshTokenExpiration
) {
}
