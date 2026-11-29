package com.commerce.identity.refresh.dto.response;

public record RefreshResponse(
        String accessToken,
        String refreshToken
) {
}
