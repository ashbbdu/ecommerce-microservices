package com.commerce.identity.security.jwks;

import com.commerce.identity.config.JwtProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@Tag(name = "JWKS", description = "Public keys for JWT verification by downstream services")
@RequiredArgsConstructor
public class JwksController {
    private final RSAPublicKey publicKey;
    private final JwtProperties jwtProperties;

    @GetMapping("/.well-known/jwks.json")
    @Operation(summary = "JSON Web Key Set — public keys used to verify identity-issued JWTs")
    @SecurityRequirement(name = "")   // public endpoint — no auth needed for Swagger
    public Map<String, Object> jwks() {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();

        String n = encoder.encodeToString(publicKey.getModulus().toByteArray());
        String e = encoder.encodeToString(publicKey.getPublicExponent().toByteArray());

        Map<String, Object> key = Map.of(
                "kty", "RSA",
                "kid", jwtProperties.kid(),
                "use", "sig",
                "alg", "RS256",
                "n", n,
                "e", e
        );

        return Map.of("keys", List.of(key));
    }

}
