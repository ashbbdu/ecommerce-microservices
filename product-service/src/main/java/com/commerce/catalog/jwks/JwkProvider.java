package com.commerce.catalog.jwks;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

@Slf4j
@Component
public class JwkProvider {
    private final JwksProperties properties;
    private final RestClient restClient;
    private final Cache<String, PublicKey> keyCache;

    public JwkProvider(JwksProperties properties) {
        this.properties = properties;

        // RestClient with explicit connect + read timeouts
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(properties.connectTimeout())
                .withReadTimeout(properties.readTimeout());
        ClientHttpRequestFactory requestFactory = ClientHttpRequestFactories.get(settings);

        this.restClient = RestClient.builder()
                .baseUrl(properties.url())
                .requestFactory(requestFactory)
                .defaultHeader("Accept", "application/json")
                .build();

        // Caffeine cache: kid → PublicKey
        this.keyCache = Caffeine.newBuilder()
                .maximumSize(properties.maxCacheSize())
                .expireAfterWrite(properties.cacheTtl())
                .removalListener((key, value, cause) ->
                        log.debug("JWKS cache eviction: kid={}, cause={}", key, cause))
                .build();

        log.info("JwkProvider initialized: url={}, cacheTtl={}, maxSize={}, connectTimeout={}, readTimeout={}",
                properties.url(), properties.cacheTtl(), properties.maxCacheSize(),
                properties.connectTimeout(), properties.readTimeout());
    }

    /**
     * Returns the RSA public key for the given kid.
     *
     * Cache-first strategy:
     *   1. Cache hit → immediate return (no HTTP)
     *   2. Cache miss → fetch JWKS, parse, build, cache, return
     *
     * All failures wrapped as JwksException for consistent handling upstream.
     */
    public PublicKey getPublicKey(String kid) {
        if (kid == null || kid.isBlank()) {
            throw new JwksException("kid must not be null or blank");
        }

        return keyCache.get(kid, this::loadPublicKey);
    }

    /**
     * Cache miss path — fetches fresh JWKS and builds key for the kid.
     */
    private PublicKey loadPublicKey(String kid) {
        log.debug("Cache miss for kid={}, fetching JWKS", kid);
        JwkSet jwkSet = fetchJwkSet();
        Jwk jwk = findKeyByKid(jwkSet, kid);
        PublicKey key = buildRsaPublicKey(jwk);
        log.info("Loaded RSA public key for kid={}", kid);
        return key;
    }

    /**
     * Fetches JWKS JSON from identity-service, deserialized to JwkSet.
     */
    private JwkSet fetchJwkSet() {
        log.debug("Fetching JWKS from {}", properties.url());
        try {
            JwkSet jwkSet = restClient.get()
                    .retrieve()
                    .body(JwkSet.class);

            if (jwkSet == null || jwkSet.keys() == null || jwkSet.keys().isEmpty()) {
                throw new JwksException("JWKS response empty or malformed from " + properties.url());
            }
            log.debug("Fetched {} key(s) from JWKS", jwkSet.keys().size());
            return jwkSet;
        } catch (RestClientException ex) {
            throw new JwksException("Failed to fetch JWKS from " + properties.url(), ex);
        }
    }

    /**
     * Finds JWK matching the kid. Throws if not found.
     */
    private Jwk findKeyByKid(JwkSet jwkSet, String kid) {
        return jwkSet.keys().stream()
                .filter(jwk -> kid.equals(jwk.kid()))
                .findFirst()
                .orElseThrow(() -> new JwksException("No key found in JWKS for kid=" + kid));
    }

    /**
     * Builds RSAPublicKey from JWK's n + e components.
     *
     * - base64url decoding (NOT standard base64) per RFC 4648 §5
     * - BigInteger positive sign (1) to prevent high-bit sign-flip
     */
    private PublicKey buildRsaPublicKey(Jwk jwk) {
        if (!"RSA".equals(jwk.kty())) {
            throw new JwksException("Expected kty=RSA, got " + jwk.kty() + " for kid=" + jwk.kid());
        }
        if (jwk.n() == null || jwk.e() == null) {
            throw new JwksException("Missing n or e in JWK for kid=" + jwk.kid());
        }

        try {
            byte[] modulusBytes = Base64.getUrlDecoder().decode(jwk.n());
            byte[] exponentBytes = Base64.getUrlDecoder().decode(jwk.e());

            BigInteger modulus = new BigInteger(1, modulusBytes);
            BigInteger exponent = new BigInteger(1, exponentBytes);

            RSAPublicKeySpec spec = new RSAPublicKeySpec(modulus, exponent);
            return KeyFactory.getInstance("RSA").generatePublic(spec);
        } catch (IllegalArgumentException ex) {
            throw new JwksException("Invalid base64url in JWK for kid=" + jwk.kid(), ex);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new JwksException("Failed to build RSA public key for kid=" + jwk.kid(), ex);
        }
    }

}
