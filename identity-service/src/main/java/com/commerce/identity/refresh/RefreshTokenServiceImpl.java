package com.commerce.identity.refresh;

import com.commerce.identity.config.JwtProperties;
import com.commerce.identity.security.jwt.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
@Transactional
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService{
    private final JwtProperties jwtProperties;
    private final RefreshTokenRepository refreshTokenRepository;


    private String hashSha256(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }


    @Override
    public String issueFor(Long userId)  {
        String rawToken = UUID.randomUUID().toString();
        String tokenHash = hashSha256(rawToken);

        RefreshTokenEntity entity = RefreshTokenEntity.builder()
                .userId(userId)
                .tokenHash(tokenHash)
                .expiredAt(Instant.now().plus(jwtProperties.refreshTokenExpiration()))
                .revoked(false)
                .build();

        refreshTokenRepository.save(entity);

        return rawToken;
    }

    @Override
    public RotationResult validateAndRotate(String rawToken) {
        String tokenHash = hashSha256(rawToken);
        RefreshTokenEntity refreshToken = refreshTokenRepository.findByTokenHash(tokenHash).orElseThrow(() ->
            new InvalidRefreshTokenException("Invalid refresh token")
        );

        System.out.println(refreshToken + " refrehs token");

        if (refreshToken.isRevoked()) {
            throw new InvalidRefreshTokenException("Refresh token already used");
        }

        if (refreshToken.getExpiredAt().isBefore(Instant.now())) {
            throw new InvalidRefreshTokenException("Refresh token expired");
        }

        refreshToken.setRevoked(true);
        String newRawToken = issueFor(refreshToken.getUserId());
        return new RotationResult(refreshToken.getUserId(), newRawToken);

    }
}
