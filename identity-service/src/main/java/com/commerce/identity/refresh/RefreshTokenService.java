package com.commerce.identity.refresh;

import java.security.NoSuchAlgorithmException;

public interface RefreshTokenService {


    String issueFor(Long userId);

    RotationResult validateAndRotate(String rawToken);

    record RotationResult(Long userId, String newRefreshToken) {}
}
