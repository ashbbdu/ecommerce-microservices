package com.commerce.catalog.security.jwt;


import com.commerce.catalog.jwks.JwkProvider;
import com.commerce.catalog.jwks.JwksProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;


@Service
@Slf4j
@RequiredArgsConstructor
public class JwtService {
    private final JwkProvider jwkProvider;
    private final JwksProperties jwksProperties;

    /**
     * Parses and verifies a JWT token.
     *
     * Verification chain (handled by jjwt):
     *   1. Parse header → extract kid via our keyLocator lambda
     *   2. keyLocator calls jwkProvider.getPublicKey(kid) → PublicKey
     *   3. jjwt verifies signature using that PublicKey
     *   4. jjwt checks iss claim matches expectedIssuer
     *   5. jjwt checks exp claim is in future (automatic for signed JWTs)
     *   6. Returns Claims (payload) if ALL checks pass
     *
     * On ANY failure (bad signature, expired, wrong issuer, kid not found),
     * jjwt throws JwtException subclass OR our code throws JwksException.
     * Both bubble up — Step 6 filter will catch and translate to 401.
     */
    public Claims parseAndVerify(String token) {
        if (token == null || token.isBlank()) {
            throw new JwtException("Token must not be null or blank");
        }

        log.debug("Verifying JWT token");

        Claims claims = Jwts.parser()
                .keyLocator(header -> {
                    String kid = (String) header.get("kid");
                    if (kid == null || kid.isBlank()) {
                        throw new JwtException("JWT header missing kid");
                    }
                    log.debug("Looking up public key for kid={}", kid);
                    return jwkProvider.getPublicKey(kid);
                })
                .requireIssuer(jwksProperties.expectedIssuer())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        log.debug("JWT verified: sub={}, iss={}, exp={}",
                claims.getSubject(), claims.getIssuer(), claims.getExpiration());

        return claims;
    }
}
