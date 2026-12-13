# MT-P1 — Spring Security Baseline + Manual JWKS Consumer

> **Status:** ✅ CLOSED (2026-12-13)
> **Scope:** Product-service pe Spring Security foundation + JWKS public key consumer banaya — identity ka trusted verifier.
> **Started:** 2026-12-12
> **Closed:** 2026-12-13
> **Actual time:** ~10h (vs 8h estimate — includes config binding debug + custom EntryPoint/AccessDeniedHandler added mid-MT)
> **End-to-end verification:** Partial — Tests 4 + 5 passed (no-token → 401 custom JSON; garbage token → 401 custom JSON). Tests 1-3 (valid flow with real identity JWT) deferred by user choice; will be verified naturally when order-service builds end-to-end integration.

---

## Scope

Product-service (catalog-service) ko identity-service-v2 ka **trusted JWT consumer** banana. Flow:

1. Client login karta hai identity-service pe → identity RS256 JWT issue karta hai with `kid` header
2. Client product-service ke endpoint pe `Authorization: Bearer <jwt>` ke saath request bhejta hai
3. Product-service JWT ke header se `kid` extract karega
4. JWKS endpoint (`/.well-known/jwks.json`) se public key fetch karega (caching ke saath)
5. Public key se signature verify karega → authentic hona chahiye + `iss` match + not expired
6. SecurityContext populate karega → role-based `@PreAuthorize` check karega
7. Business logic execute karega

**End of MT-P1 deliverable:** Valid JWT accepted, invalid rejected, all with proper 401 JSON response.

---

## MT-P1 Step map

| Step | Title | Hours | Status |
|---|---|---|---|
| 1 | pom.xml — security + jjwt + caffeine deps | 10m | ✅ |
| 2 | application properties — JWKS config | 10m | ✅ |
| 3 | `JwksProperties` record | 20m | ✅ |
| 4 | `JwkProvider` full — skeleton + fetch + parse + cache + timeouts + error handling (consolidated code-first) | 1.5h | ✅ |
| 5 | `JwtService` — JWT parse + verify using jjwt keyLocator pattern | 1h | ✅ |
| 6 | `SecurityConfig` + `SecurityErrorResponseWriter` + `JwtAuthenticationFilter` — full filter chain | 1.5h | ✅ |
| 7 | `/me-check` endpoint + `@PreAuthorize` + Custom EntryPoint/AccessDeniedHandler + AuthorizationDeniedException handler | 1h | ✅ |
| 8 | End-to-end verify + MT close (Tests 4+5 passed; 1-3 deferred to natural order-service integration) | 30m | ✅ |

---

## Files

### NEW (Step 1 - Step 4A so far)

- `jwks/JwksProperties.java` — config record
- `jwks/JwkProvider.java` — JWKS consumer (skeleton)
- `.env.example` — env template

### MODIFY (Step 1 - Step 4A so far)

- `pom.xml` — +5 deps (security + jjwt + caffeine)
- `application-dev.properties` — JWKS block
- `application-prod.properties` — JWKS block (strict)
- `.env` — JWKS env vars
- `CatalogServiceApplication.java` — `@EnableConfigurationProperties`

### UPCOMING (Step 4B onwards)

- `jwks/Jwk.java` + `jwks/JwkSet.java` — DTO records (Step 4B)
- `security/jwt/JwtService.java` — verification service (Step 5)
- `security/SecurityConfig.java` — filter chain (Step 6)
- `security/jwt/JwtAuthenticationFilter.java` — Step 6 wiring

---

## Concepts introduced (progressive)

### Step 1 — Dependency architecture

**`spring-boot-starter-security`:** Foundation framework. Auto-configs default filter chain. Side effect: all endpoints become 401 by default until SecurityConfig defines rules.

**jjwt three-artifact split:**
- `jjwt-api` (compile) — public interfaces (`Jwts`, `JwtParser`, `Claims`)
- `jjwt-impl` (runtime) — default impl
- `jjwt-jackson` (runtime) — JSON (de)serialization using Jackson

**Why split:** Facade pattern — compile against stable interface, runtime impl swappable. Same as SLF4J + Logback.

**Version pinning (0.13.0):** Must match identity-service-v2 for signing/verification compatibility. Different versions = subtle API differences (0.11.x `setSigningKey` vs 0.12.x+ `verifyWith`).

**Caffeine 3.3.1:** High-performance in-memory cache. Will cache RSAPublicKey by `kid` to avoid HTTP call on every request.

---

### Step 2 — Config binding patterns

**Placeholder patterns:**
```properties
foo=${BAR}              # fail-fast — no default
foo=${BAR:default}      # sensible default
```

**Decision rule:**
- Critical config (URLs, secrets, issuer) → fail-fast (no default)
- Non-critical (timeouts, cache sizes) → sensible default

**Spring Boot relaxed binding:** Env vars auto-map to properties:
```
IDENTITY_JWKS_URL → identity.jwks.url
```
Properties file lines become documentation of expected keys, not mandatory for binding.

See `MT-P1_config_binding_notes.md` for deep-dive on this with session-caught gotchas.

---

### Step 3 — Type-safe configuration via records

**`@ConfigurationProperties` + record pattern:**
```java
@Validated
@ConfigurationProperties(prefix = "identity.jwks")
public record JwksProperties(
    @NotBlank @URL String url,
    @NotNull Duration cacheTtl,
    @NotNull Duration connectTimeout,
    @NotNull Duration readTimeout,
    @NotBlank String expectedIssuer,
    @NotNull @Min(1) Integer maxCacheSize
) {}
```

**Why record:**
- Immutable by language-level enforcement (vs mutable class with Lombok)
- Spring Boot 3+ treats records as first-class for `@ConfigurationProperties`
- Implicit `@ConstructorBinding` (no annotation needed)

**Why `@Validated` critical:** Class-level opt-in. Without it, all field-level validation annotations silently ignored.

**Why wrapper `Integer` not primitive `int`:** Primitive silently defaults to 0 when property missing. Wrapper + `@NotNull` fails fast. Learned the hard way in identity MT29.

**Why `@URL`:** Hibernate Validator extension (not in standard Jakarta). Catches malformed URL at startup.

---

### Step 4A — JwkProvider skeleton + constructor design

**Why constructor-based init (not `@PostConstruct` or separate `@Bean`):**
1. `final` fields → thread-safe without synchronization
2. Bean fully initialized before injection (no partial state)
3. Fail-fast at startup (not runtime NPE)
4. Follows Spring's post-field-injection-deprecation convention

**Why `@Component` here (not `@Bean` method):**
Stateful service with internal setup. `@Component` + constructor keeps everything in one file. If RestClient or Cache needed reuse across services, would refactor to separate `@Configuration` + `@Bean` methods.

**Why `RestClient`:** Spring 6.1+ synchronous HTTP client — modern replacement for deprecated `RestTemplate`. `WebClient` is reactive overkill for sync call.

**Why `Cache<String, PublicKey>` interface (not `RSAPublicKey`):** Future EC key support without API change.

**Why `expireAfterWrite` (not `expireAfterAccess`):** Guaranteed rotation check every TTL, not read-activity-based (hot kid would never refresh otherwise).

**Why no network call in constructor:** Constructor should be fast + side-effect-free. Lazy fetch on first `getPublicKey()` call — cleaner. Startup doesn't depend on identity being up.

---

### Step 4B — Fetch + parse logic (IN PROGRESS)

Content to be added when Step 4B completes:
- JWKS JSON structure (RFC 7517)
- base64url vs base64 (JWK uses URL-safe variant)
- `BigInteger(1, bytes)` positive sign requirement
- RSA public key reconstruction from `n` + `e` via `KeyFactory`
- DTO deserialization choice (typed records vs raw Map)

---

## Bugs caught / design decisions during implementation

### Step 1 — Missing `spring-boot-starter-security`

Initial pom update added 4 of 5 required deps — security starter accidentally skipped. User thought Spring Boot BOM auto-includes it. **Fix:** Added explicitly. BOM manages *versions*, starters must be explicitly declared for *classpath*.

**Interview takeaway:** `starter-*` adds classpath, BOM manages versions. These are separate concerns.

---

### Step 2 — Env var naming misalignment

Initial `.env` had `IDENTITY_JWT_ISSUER` which did NOT auto-map to `identity.jwks.expected-issuer` via relaxed binding (different middle components). Required explicit placeholder line in properties file as bridge.

**Fix:** Renamed env var to `IDENTITY_JWKS_EXPECTED_ISSUER` — matches property via relaxed binding → no explicit placeholder bridge needed (though kept for documentation).

**Interview takeaway:** Env var naming discipline matters. UPPERCASE_UNDERSCORE must mirror property's lowercase-dot-dash components for auto-binding.

---

### Step 2 — `.env` `;` comment syntax (bash gotcha)

Chat text accidentally pasted into `.env` with `;` prefix. Bash does NOT treat `;` as comment (it's a command separator). Caused silent parse behavior.

**Fix:** Use `#` prefix for comments in `.env`.

---

### Step 3 — Validation seemingly "not firing" on missing properties

Hours of debug revealed this was NOT a validator bug. Spring Boot's relaxed env binding was quietly filling in values from env vars when properties file entries were commented out. Validation correctly fires only when property + env var both missing.

**Interview takeaway:** When "validation isn't working," investigate relaxed binding and default fallback patterns FIRST before suspecting the validator.

---

### Step 4A — Constructor name typo

Accidentally named constructor `JwksProperties` (matching parameter type) instead of `JwkProvider` (matching class name). Would have compiled as a method, Java would auto-generate no-arg default constructor, final fields would be uninitialized → compile error.

**Interview takeaway:** `final` fields are a safety net — same bug without `final` would silently create a bean with null fields, NPE at runtime (much harder to debug).

---

### Step 4A — Missing `getPublicKey()` method stub

Method body planned to throw `UnsupportedOperationException` for Step 4B placeholder. Initially missed. Would have blocked Step 5 (JwtService) compile.

**Interview takeaway:** Even WIP skeletons need API surface exposed so downstream work can start in parallel (classic "contract-first design").

---

## Code highlights (progressive)

Content will be added per step. Current:

### JwksProperties record (Step 3)
```java
@Validated
@ConfigurationProperties(prefix = "identity.jwks")
public record JwksProperties(
    @NotBlank @URL String url,
    @NotNull Duration cacheTtl,
    @NotNull Duration connectTimeout,
    @NotNull Duration readTimeout,
    @NotBlank String expectedIssuer,
    @NotNull @Min(1) Integer maxCacheSize
) {}
```

### JwkProvider skeleton (Step 4A)
```java
@Slf4j
@Component
public class JwkProvider {
    private final JwksProperties properties;
    private final RestClient restClient;
    private final Cache<String, PublicKey> keyCache;

    public JwkProvider(JwksProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.url())
                .build();
        this.keyCache = Caffeine.newBuilder()
                .maximumSize(properties.maxCacheSize())
                .expireAfterWrite(properties.cacheTtl())
                .build();
        log.info("JwkProvider initialized with JWKS URL: {}, cache TTL: {}, max size: {}",
                properties.url(), properties.cacheTtl(), properties.maxCacheSize());
    }

    public PublicKey getPublicKey(String kid) {
        throw new UnsupportedOperationException("Implementation pending — Step 4B");
    }
}
```

---

## Interview framing (FINAL — polished for mock interviews)

### 90-second elevator pitch
> *"MT-P1 wires product-service as a trusted JWT consumer of identity-service. The system uses RS256 asymmetric signing where identity holds the private key and product-service fetches the public key via the standard JWKS endpoint. I built the JWKS consumer manually — fetch via Spring 6.1 RestClient with explicit connect/read timeouts, parse the JWK JSON format (RFC 7517), reconstruct the RSAPublicKey from the `n` and `e` base64url-encoded components using `KeyFactory` with `RSAPublicKeySpec`, and cache keyed by `kid` in a Caffeine cache with TTL-based eviction. The JWT verification uses jjwt 0.13's `keyLocator` lambda pattern which calls my JwkProvider during parsing — jjwt handles the signature check and standard claim validation via `requireIssuer`. The filter populates SecurityContextHolder with a `UsernamePasswordAuthenticationToken` carrying the subject as principal and `ROLE_` prefixed authority for Spring's `hasRole()` semantics."*

### Key design decisions worth articulating

1. **Why manual JWKS parsing over Nimbus library** — deeper understanding of JWK spec, reuses Caffeine knowledge from identity MT29 rate limiting, matches the "one less dependency" preference for core auth path.

2. **Why `keyLocator` over pre-fetching** — chicken-and-egg problem: JWT header determines which key to use, so key resolution MUST happen during parsing, not before. jjwt's `keyLocator` is purpose-built for this.

3. **Why 4 separate denial handlers** (not just filter catches) — Spring Security 6 has 4 distinct denial paths: filter-level token errors (handled in catch blocks), no-authentication (AuthenticationEntryPoint), URL-level role fail (AccessDeniedHandler), method-level `@PreAuthorize` fail (via `AuthorizationDeniedException` bubbling to `@RestControllerAdvice`). All four must write consistent JSON for API consistency.

4. **Why SignatureException is caught separately** — it's in `io.jsonwebtoken.security` hierarchy, NOT `JwtException` tree. A `catch (JwtException e)` would miss it entirely. Common bug in older filters.

5. **Why cache `expireAfterWrite` not `expireAfterAccess`** — guaranteed rotation check every TTL regardless of hot-key read activity. With access-based eviction, a frequently-used kid would never refresh.

6. **Why `BigInteger(1, bytes)` positive sign** — without the `1` (positive signum), Java interprets the byte array in two's complement. If modulus bytes have high bit set, you get a negative modulus → every signature verification fails. Classic subtle bug.

7. **Why `@Validated` class-level + `Integer` wrapper + `@NotNull`** — primitive `int` silently defaults to 0 when property missing → zero-capacity bucket runs silently. Wrapper + validation + explicit class-level `@Validated` opt-in gives fail-fast behavior at startup.

### Common interview follow-ups + prepared answers

**Q: What happens if identity-service is down?**
> *"Current failure mode: first request after cache miss throws JwksException (wrapping RestClientException) → filter's generic catch → 401 'Authentication Failed'. Partial mitigation already in place: Caffeine cache serves stale keys during outages up to TTL (30min). Phase 7B/7C enhancements: Resilience4j circuit breaker on JWKS fetch + fallback cache with longer TTL for graceful degradation."*

**Q: How does this handle key rotation?**
> *"RFC 7517 supports multi-key JWKS — array of keys with distinct `kid`s. During rotation, identity exposes BOTH old + new key for a grace period (say 48 hours). My JwkProvider cache handles this naturally — each `kid` is a separate cache entry. If a token's kid doesn't match current cache, we fetch JWKS and find it there (if within grace period). Fully automatic rotation handling with zero code changes."*

**Q: Why not use Spring Security's built-in OAuth2 Resource Server?**
> *"Spring Security's `spring-boot-starter-oauth2-resource-server` has JWK URL support out of the box — that's the production-grade path for larger teams. I chose manual implementation for this project because: (1) learning value — understanding the primitives, (2) fits the custom claim structure we have (role claim naming convention), (3) one fewer dependency. For production deployment, I'd migrate to oauth2-resource-server once the custom claim handling is stabilized."*

**Q: How do you test this without identity running?**
> *"Two layers: (1) unit tests with mocked JwkProvider — verify filter behavior for various exception types without network, (2) Testcontainers in Phase 7B — spin up real identity-service in integration tests and verify end-to-end flow. The manual smoke tests I ran already validate no-token → 401 'Authentication Required' and garbage token → 401 'Invalid Token' through the full filter chain."*

### Metrics that would be interview-ready in Phase 7B
- `jwks.fetch.success` counter (how often we hit identity)
- `jwks.fetch.failure` counter (identity downtime detection)
- `jwks.cache.hit_ratio` gauge (verifies cache working)
- `jwt.verify.success` + `jwt.verify.failure{reason}` counters (tagged by ExpiredJwtException/SignatureException/etc.)

---

## OLD DRAFT (superseded by final framing above)

> *"MT-P1 wires product-service as a trusted consumer of identity-service's JWKS endpoint. I use Spring Security for the filter chain foundation, jjwt 0.13.0 for RS256 verification (matching identity's signing version to avoid API drift), and Caffeine for in-memory caching of parsed RSA public keys keyed by `kid`. Config binding uses Spring Boot's `@Validated` record pattern with `@ConfigurationProperties` for type-safe, fail-fast startup validation — critical fields like URL and expected issuer have no defaults, while non-critical timeouts and cache sizes carry sensible defaults for dev convenience. Public key reconstruction from JWK's `n`/`e` components is done manually via `KeyFactory` + `RSAPublicKeySpec` rather than using Nimbus JOSE+JWT library, giving deeper understanding of the JWK spec (RFC 7517) and avoiding library opinion — worth the ~2h extra for learning depth."*

Content expands as MT progresses.

---

## Pending enhancements (to be deferred post-MT-P1)

- JWKS key rotation support (multi-key cache + grace period) — Phase 7C
- Automated key rotation scheduler on identity side — Phase 9
- Vault/KMS integration for private key management — Phase 9
- Distributed JWKS cache (Redis) for multi-instance product-service — Phase 7C

---

## Next (Step 4B)

Implement `getPublicKey()` with fetch + parse logic:
1. Create `Jwk.java` + `JwkSet.java` DTOs
2. `fetchJwkSet()` via RestClient
3. `findKeyByKid()` via stream
4. `buildRsaPublicKey()` via Base64.getUrlDecoder + BigInteger + KeyFactory

---

## Reference

- RFC 7517 — JSON Web Key (JWK)
- RFC 7518 — JSON Web Algorithms (JWA)
- RFC 8615 — Well-known URIs
- Identity MT31 revision: `../../../identity-service-v2/docs/claude/revision/MT31_rs256_jwks.md` — JWKS producer side
- Learning notes: `MT-P1_config_binding_notes.md` — Spring Boot config binding deep-dive from session gotchas
