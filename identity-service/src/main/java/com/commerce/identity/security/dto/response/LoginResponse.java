package com.commerce.identity.security.dto.response;

import com.commerce.identity.user.Role;
import com.commerce.identity.user.dto.response.UserResponse;

import java.time.Instant;

public record LoginResponse (
        String accessToken,
        String refreshToken,
        UserResponse user
) {}
