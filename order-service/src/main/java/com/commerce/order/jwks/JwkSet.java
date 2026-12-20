package com.commerce.order.jwks;

import java.util.List;

public record JwkSet(
        List<Jwk> keys
) {
}
