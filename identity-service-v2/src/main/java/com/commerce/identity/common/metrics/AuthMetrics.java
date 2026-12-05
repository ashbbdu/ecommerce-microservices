package com.commerce.identity.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class AuthMetrics {
    private final Counter loginSuccessCounter;
    private final Counter loginFailureCounter;
    private final Counter userRegisteredCounter;

    public AuthMetrics(MeterRegistry meterRegistry) {
        this.loginSuccessCounter = Counter.builder("auth.login.success")
                .description("Successful login attempts")
                .register(meterRegistry);

        this.loginFailureCounter = Counter.builder("auth.login.failure")
                .description("Failed login attempts")
                .register(meterRegistry);

        this.userRegisteredCounter = Counter.builder("auth.user.registered")
                .description("Users registered")
                .register(meterRegistry);
    }

    public void incrementLoginSuccess() {
        loginSuccessCounter.increment();
    }

    public void incrementLoginFailure() {
        loginFailureCounter.increment();
    }

    public void incrementUserRegistered() {
        userRegisteredCounter.increment();
    }
}
