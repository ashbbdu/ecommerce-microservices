package com.commerce.identity.common.ratelimit;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

//nested record
@Validated
@ConfigurationProperties(prefix = "rate-limit")
public record RateLimitProperties(
        Limit login,
        Limit register,
        Limit refresh
) {

    public record Limit(
            @NotNull @Min(1)  Integer capacity, // will create like rate-limit.login.capacity
            @NotNull @Min(1) Integer refillTokens,
            @NotNull Duration refillDuration
    ) {}
}
