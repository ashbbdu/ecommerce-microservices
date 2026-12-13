package com.commerce.catalog.jwks;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Jwk(
        String kty, // Key Type — must be "RSA"
        String kid, // Key ID — matches JWT header's kid claim
        String use, // Public Key Use — "sig" for signature verification
        String alg, // Algorithm — "RS256"
        String n,   // RSA modulus (base64url encoded)
        String e    // RSA exponent (base64url, typically "AQAB" = 65537)
) {
}
