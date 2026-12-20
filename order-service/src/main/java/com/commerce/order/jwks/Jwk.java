package com.commerce.order.jwks;

public record Jwk(
        String kty,
        String kid,
        String use,
        String alg,
        String n,
        String e
) {
}
