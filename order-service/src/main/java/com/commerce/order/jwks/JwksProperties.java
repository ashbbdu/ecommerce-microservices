package com.commerce.order.jwks;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "identity.jwks")
public record JwksProperties (
        @NotBlank @URL String url,
        @NotBlank String expectedIssuer,
        @NotNull Duration cacheTtl,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout,
        @NotNull @Min(1) Integer maxCacheSize
        ) {
}
