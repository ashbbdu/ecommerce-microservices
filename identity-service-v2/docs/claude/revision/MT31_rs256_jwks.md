# MT31 — RS256 Asymmetric Signing + JWKS Endpoint (Hinglish)

> **Status:** ✅ Complete (2026-12-11) — Fourth MT of Phase 6 (Advanced). Phase 6 closes here.

## Scope

Migrate JWT signing from HS256 (symmetric shared secret) to RS256 (asymmetric RSA public/private key pair). Expose public key via standard `/.well-known/jwks.json` endpoint per RFC 7517 / RFC 8615. Foundation for Phase 7 cross-service auth — product/order/notification services verify identity's tokens locally using fetched public key, without ever seeing the private key.

## Files

### New
- **NEW** `keys/private_key.pem` — RSA 2048-bit private key (git-ignored)
- **NEW** `keys/public_key.pem` — RSA 2048-bit public key (git-ignored)
- **NEW** `config/KeyLoader.java` — @Configuration with @Bean methods loading PEM → RSAPrivateKey + RSAPublicKey
- **NEW** `security/jwk/JwksController.java` — exposes `/.well-known/jwks.json` with JWK-formatted public key

### Modified
- **MODIFY** `config/JwtProperties.java` — removed `secret`, added `privateKeyPath`, `publicKeyPath`, `kid`
- **MODIFY** `security/jwt/JwtService.java` — RS256 signing with private key, verification with public key, kid in header
- **MODIFY** `security/SecurityConfig.java` — permitAll for `/.well-known/jwks.json`
- **MODIFY** `application-dev.properties` + `application-prod.properties` — key paths + kid properties
- **MODIFY** `.gitignore` — added `keys/`

## Concepts introduced

### 1. Symmetric (HS256) vs asymmetric (RS256) tradeoff
- **HS256:** same secret signs + verifies; sharing with consumers = giving them forging power. Any leak compromises entire ecosystem.
- **RS256:** private key signs (identity only), public key verifies (anyone). Consumers get verification capability without forging capability. Trust asymmetry preserved.

### 2. RSA key pair components
- **Private key:** holds modulus `n` + private exponent `d` + prime factors `p`, `q`, CRT precomputed values. Capable of signing + verifying. Stays on identity-service only.
- **Public key:** holds modulus `n` + public exponent `e` only. Capable of verifying only. Safe to publish.
- Mathematical relationship: `(message^d)^e mod n = message` — public operation "undoes" private operation, verifying signature authenticity.

### 3. PEM / DER / PKCS8 / X.509 encoding layers
- **PEM:** text wrapping (`-----BEGIN ... -----`) + base64 body — human-friendly transport
- **DER:** binary ASN.1 structure underneath PEM's base64
- **PKCS8:** standard binary format for private keys (DER structure)
- **X.509:** standard binary format for public keys (reused from SSL cert format)
- Loading pipeline: PEM text → strip headers + base64 decode → DER bytes → KeySpec wrapper (PKCS8 or X.509) → KeyFactory parse → RSAKey object

### 4. `kid` (Key ID) — rotation enabler
- Arbitrary string identifier for a key pair (e.g., `"key-2026-12"`)
- Placed in JWT header: `{"alg":"RS256","kid":"key-2026-12",...}`
- Placed in JWKS entry: `{"kty":"RSA","kid":"key-2026-12",...}`
- Consumer matches JWT's kid to JWKS entry's kid to pick correct public key
- Enables multi-key JWKS during rotation overlap (old + new keys coexist until old tokens expire)

### 5. Well-known URI convention (RFC 8615)
- `/.well-known/` directory reserved for IETF-standardized discovery endpoints
- `/.well-known/jwks.json` is OAuth 2.0 / OIDC standard path
- Public by design — public keys are public information
- Auto-discovered by any JWKS-aware consumer library (Spring Security OAuth 2.0, Node passport-jwt, Python PyJWT)

### 6. JWK (JSON Web Key) format per RFC 7517
- `n`, `e` — the actual public key math (base64-URL encoded)
- `kty` — key type (RSA / EC / oct / OKP) — enables parser dispatch
- `kid` — key identifier for rotation + multi-key lookups
- `use` — intended purpose (`sig` signing vs `enc` encryption)
- `alg` — specific algorithm the key is for (RS256 / RS384 / PS256 etc.)
- URL-safe base64 (no `+`, `/`, `=` characters) — URL/JSON safe

### 7. KeyLoader bean pattern
- @Configuration class with two @Bean methods producing RSAPrivateKey + RSAPublicKey
- Spring auto-detects and wires beans by type into JwtService + JwksController
- Loading happens once at startup; fail-fast if files missing/corrupt via `throws Exception`
- Alternative to runtime loading: zero re-loads during service lifetime

### 8. Fluent API with sub-builder (`.header()` + `.and()`)
- jjwt's builder has main (payload) chain + header sub-chain
- `.header()` enters header configuration mode
- `.keyId(...)` sets kid in header
- `.and()` exits back to main builder for payload setup
- Pattern: typed sub-builders for grouped configuration, exit marker to return to parent

### 9. JWKS = pure serialization, not generation
- RSAPublicKey already loaded in memory by KeyLoader at startup
- JwksController extracts (n, e) via `.getModulus()` + `.getPublicExponent()`
- Base64-URL-encodes BigInteger bytes → strings
- Wraps in JWK map structure → JSON response
- Consumer (product-service in Phase 7) reverses: base64-decode → BigInteger → RSAPublicKeySpec → KeyFactory.generatePublic → RSAPublicKey (same key)

### 10. Metadata fields vs key math
- `n`, `e` = cryptographic content (defines the key)
- `kty`, `kid`, `use`, `alg` = operational metadata (helps consumers use the key correctly)
- Without metadata: key math still works but rotation, multi-purpose, algorithm disambiguation break
- Standard compliance: Google, Auth0, Okta, AWS Cognito all expose complete JWK — interop with any OIDC library

## Code highlights

### KeyLoader (PEM → RSAKey)
```java
@Bean
public RSAPrivateKey privateKey() throws Exception {
    String pem = Files.readString(Path.of(jwtProperties.privateKeyPath()));
    String stripped = pem
        .replace("-----BEGIN PRIVATE KEY-----", "")
        .replace("-----END PRIVATE KEY-----", "")
        .replaceAll("\\s", "");
    byte[] decoded = Base64.getDecoder().decode(stripped);
    PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(decoded);
    return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(keySpec);
}
```

### JwtService RS256 signing
```java
return Jwts.builder()
    .header().keyId(jwtProperties.kid()).and()
    .subject(user.getUsername())
    .issuedAt(Date.from(now))
    .issuer(jwtProperties.issuer())
    .expiration(Date.from(expiry))
    .claim("role", role)
    .signWith(privateKey, Jwts.SIG.RS256)
    .compact();
```

### JwksController (RSAPublicKey → JWK JSON)
```java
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
```

## Bugs / decisions during implementation

### Decision 1 — File path vs env-var-embedded keys
Keys stored as PEM files; path configured via properties. Alternatives considered: embed full PEM content in env var (hard to escape multi-line + special chars), hardcode in code (security disaster). File path pattern integrates naturally with K8s Secret volume mounts in production.

### Decision 2 — Single key, no rotation automation
MT31 implements single-key setup. Rotation requires manual key regeneration + kid update + restart (forces logout of active sessions). Multi-key JWKS exposure (both old + new during overlap) deferred to Phase 9 production hardening alongside Vault/KMS integration.

### Decision 3 — Package naming `jwk/` (singular)
User created at `security/jwk/` vs suggested `security/jwks/` (plural matches "JSON Web Key SET" acronym). Functionally identical; accepted as-is for pragmatic reasons.

### Decision 4 — Specific `/.well-known/jwks.json` permitAll vs wildcard `/.well-known/**`
User chose specific path; suggestion was wildcard. Specific = principle of least privilege; wildcard = future-proof for openid-configuration, security.txt. Both valid; specific accepted.

### Learning 1 — `PKCS8EncodedKeySpec` naming trap
Student asked "why wrap decoded bytes in 'EncodedKeySpec'?" Clarified: two independent encodings exist — base64 (transport) and PKCS8 (structure). Base64 decode removes transport wrapping; PKCS8 structure remains until KeyFactory parses it. KeySpec name describes content format, not an action.

### Learning 2 — `.header().keyId(...).and()` fluent API
Student asked about `.and()` purpose. Clarified: `.header()` enters sub-builder (only header methods available), `.and()` exits back to main builder for payload setup. Without `.and()`, calling `.subject(...)` on HeaderBuilder = compile error.

### Learning 3 — JWK metadata fields beyond n, e
Student asked why kty, kid, use, alg exist if only n+e define the key. Clarified: metadata enables rotation (kid), key type disambiguation (kty), purpose distinction (use), algorithm hinting (alg). Standard compliance = interop with any OAuth 2.0 / OIDC consumer library.

### Learning 4 — public key reconstruction on consumer side
Student asked "will product-service generate the public key?" Clarified: product-service doesn't generate, it RECONSTRUCTS the equivalent RSAPublicKey from (n, e) using `RSAPublicKeySpec` + `KeyFactory`. Mathematical key identity preserved — both identity and product hold the SAME public key, just reached via different code paths (PEM parsing vs JWK deserialization).

## Testing performed

| Test | Result |
|---|---|
| `GET /.well-known/jwks.json` returns valid JWK | ✅ kty=RSA, kid=key-2026-12, use=sig, alg=RS256, n=342-char base64, e=AQAB |
| Login returns JWT with RS256 header | ✅ `{"kid":"key-2026-12","alg":"RS256"}` in decoded header |
| JWT signature valid under RSA (jwt.io cross-check) | ✅ jwt.io accepts public key from PEM, shows "Signature Verified" |
| Protected endpoint accepts RS256 JWT | ✅ `/api/v1/users/me` returns user data |
| Public modulus length matches 2048-bit RSA | ✅ base64 string ~342 chars → ~256 bytes → 2048 bits |
| Public exponent = 65537 | ✅ `"e": "AQAB"` |

## Interview framing

> *"MT31 migrates identity's JWT signing from HS256 shared-secret to RS256 asymmetric keys + exposes public keys via standard JWKS endpoint. RS256 separates signing authority (private key, identity only) from verification capability (public key, anyone). Consumers verify tokens locally using fetched public key — no per-request network call to identity, no shared secret to compromise. Private key leaked only compromises identity; public key leak is normal (public keys are public). RFC 8615 well-known URI path `/.well-known/jwks.json` enables auto-discovery by any JWKS-aware library — Spring OAuth2, Node passport-jwt, Python PyJWT all expect this path. JWK format (RFC 7517): kty+kid+use+alg+n+e. `kid` enables zero-downtime key rotation via multi-key JWKS during rotation overlap. Loading via KeyLoader @Configuration bean producing RSAPrivateKey + RSAPublicKey from PEM files at startup; fail-fast if files missing/malformed. JwtService unchanged in API surface — same `issueToken`/`extractSubject`/etc. methods, different backing crypto. JwksController does pure serialization: extracts (n, e) from already-loaded RSAPublicKey, base64-URL-encodes, wraps in JWK structure. Phase 7 preview: product-service fetches JWKS on startup, parses JWK array, reconstructs equivalent RSAPublicKey objects, caches by kid, verifies incoming JWTs locally — identity's per-request involvement = zero. Identity down ≠ consumer down for existing tokens. Industry pattern used by Keycloak, Auth0, Okta, AWS Cognito, Google IAP."*

## Pending enhancements (deferred)

- **Multi-key JWKS for rotation** — current single-key implementation forces logout during rotation. Phase 9 adds dual-serve: both old + new keys exposed in JWKS during overlap, old tokens continue verifying until natural expiry.
- **Automated rotation scheduler** — scheduled task generates new key pair + updates JWKS + retires old after TTL. Phase 9.
- **Vault/KMS integration** — PEM files replaced by secret manager-backed loading. Phase 9.
- **Multi-key support in JwtService** — currently signs with single configured key; rotation needs ability to sign with new key while JWKS still exposes old.
- **Consumer-side JWKS client library** — product-service will implement JWKS fetching + caching + kid-based lookup in Phase 7.

## Phase 6 closes

Phase 6 complete with MT31. Summary of Phase 6:

- ✅ MT28 — Refresh tokens with rotation + reuse detection (OAuth 2.0 pattern)
- ✅ MT29 — Per-IP token bucket rate limiting (Bucket4j + Caffeine)
- 📝 MT30 — Deferred to Phase 7 alongside order-service outbox pattern
- ✅ MT31 — RS256 + JWKS (this MT)

## Next

**Phase 7 begins** — microservice integration. Resume product-service from MT10 state:
1. Add Spring Security + JWT validation filter
2. Fetch JWKS from identity at startup
3. Parse JWK array into cached RSAPublicKey map (keyed by kid)
4. Verify incoming JWTs using cached public key
5. Add role-based access via @PreAuthorize
6. CorrelationIdFilter pattern reuse from MT23

First real cross-service auth integration. Proves MT31's architectural foundation works end-to-end.
