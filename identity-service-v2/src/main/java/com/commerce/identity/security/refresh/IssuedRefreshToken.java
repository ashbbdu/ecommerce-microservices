package com.commerce.identity.security.refresh;

public record IssuedRefreshToken(
        String rawToken,
        RefreshTokenEntity entity // keep this for now we will use this in MT30 Phase 7
) {
}
