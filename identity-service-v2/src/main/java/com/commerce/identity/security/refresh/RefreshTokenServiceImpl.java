package com.commerce.identity.security.refresh;

import com.commerce.identity.config.JwtProperties;
import com.commerce.identity.user.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
@Transactional
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService{
    private final RefreshTokenRepository refreshTokenRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final JwtProperties jwtProperties;

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available (impossible on standard JVM)", e);
        }
    }

    @Override
    public IssuedRefreshToken issueNew(UserEntity user) {
        String rawToken = generateRawToken();
        String familyId = UUID.randomUUID().toString();

        RefreshTokenEntity entity = RefreshTokenEntity
                .builder()
                .user(user)
                .tokenHash(hash(rawToken))
                .familyId(familyId)
                .parent(null)
                .expiresAt(Instant.now().plus(jwtProperties.refreshTokenExpiration()))
                .build();

        RefreshTokenEntity saved = refreshTokenRepository.save(entity);
        return new IssuedRefreshToken(rawToken , saved);
    }

    @Override
    public IssuedRefreshToken rotate(String rawRefreshToken) {
        String hashedToken = hash(rawRefreshToken); // this is old raw token only used for getting the hash from db
        String newRawToken = generateRawToken();
        RefreshTokenEntity refreshToken = refreshTokenRepository
                .findByTokenHash(hashedToken).orElseThrow(() -> new InvalidRefreshTokenException("Invalid Refresh Token"));


        if(refreshToken.isRevoked()) {
            throw new InvalidRefreshTokenException("Refresh token reuse detected");
        }

        if(!refreshToken.isActive()) {
            throw new InvalidRefreshTokenException("Refresh token expired");
        }

        RefreshTokenEntity newRefreshToken = RefreshTokenEntity
                .builder()
                .user(refreshToken.getUser())
                .tokenHash(hash(newRawToken))
                .familyId(refreshToken.getFamilyId())
//                .parent(refreshToken.getParent())
                .parent(refreshToken) // so current object becomes parent
                .expiresAt(Instant.now().plus(jwtProperties.refreshTokenExpiration()))
                .build();

        RefreshTokenEntity saved = refreshTokenRepository.save(newRefreshToken);

        refreshToken.revoke();
        return new IssuedRefreshToken(newRawToken , saved);
    }


    @Override

    public void revoke(String rawRefreshToken) {
//        String hashedToken = hash(rawRefreshToken); // this is old raw token only used for getting the hash from db
//        RefreshTokenEntity refreshToken = refreshTokenRepository
//                .findByTokenHash(hashedToken).orElseThrow(() -> new InvalidRefreshTokenException("Invalid Refresh Token"));
//
//       refreshToken.revoke();

        String hashedToken = hash(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(hashedToken)
                .ifPresent(RefreshTokenEntity::revoke);
    }
}
