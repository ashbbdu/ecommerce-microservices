package com.commerce.identity.security.dto.response;

import com.commerce.identity.user.dto.response.UserResponse;

public record LoginResponse(
        String accessToken,
        UserResponse user
) {
}
