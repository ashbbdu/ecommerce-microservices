package com.commerce.catalog.jwks;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record JwkSet(
        List<Jwk> keys
) {
}
