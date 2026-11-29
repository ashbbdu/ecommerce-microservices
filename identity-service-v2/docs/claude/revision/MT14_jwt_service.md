# Identity-v2 MT14 — JwtService + JwtProperties (HS256/HS512 monolith JWT)

> **Covers:** identity-v2 MT14 (`JwtProperties` record, `JwtService` for issue + extract + validate JWT; replaces placeholder token in AuthServiceImpl with real signed JWT).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/config/JwtProperties.java` + `security/jwt/JwtService.java` (original uses RS256; we start HS256, MT31 migrates).
> **Follow-up:** MT15 (JwtAuthenticationFilter skeleton — uses JwtService.extractSubject + isTokenValid to protect endpoints).

---

## Why this MT exists

MT13 login returned placeholder `"eyz..."` token. **MT14 generates real signed JWT.**

**Why HS256 (symmetric) now, not RS256:**
- Simpler mental model — single secret signs + verifies
- Only safe for monolith (identity-service signs + verifies within itself)
- MT31 upgrades to RS256 (asymmetric, microservice-ready — catalog verifies via JWKS without identity's secret)
- Original identity also progressed HS256 → RS256 (see commented-out HS256 code in `identity-service/.../JwtService.java`)

**Why at MT14:**
- MT13 built login infrastructure with placeholder slot
- MT15-16 will build JwtAuthenticationFilter (verify tokens on protected endpoints)
- Filter needs `JwtService.extractSubject` + `isTokenValid`
- MT14 provides both sides: issue (login) + verify (filter)

---

## Core concept 1: What is JWT

RFC 7519 standard stateless authentication token. 3 base64-encoded parts separated by dots:

```
eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJtdDE0QHguY29tIiwiaXNzIjoiaWRlbnRpdHktc2VydmljZS12MiIsInJvbGUiOiJST0xFX1VTRVIifQ.X3-signature-bytes
└─── header ────┘.└──────────── payload ────────────────┘.└─── signature ──┘
```

### Part 1: Header
```json
{"alg": "HS512", "typ": "JWT"}
```
Algorithm + token type.

### Part 2: Payload (claims)
```json
{
    "sub": "mt14@x.com",
    "iss": "identity-service-v2",
    "iat": 1795977425,
    "exp": 1795981025,
    "role": "ROLE_USER"
}
```
Base64-encoded, NOT encrypted — anyone can decode + read. Signature prevents tampering.

### Part 3: Signature
```
HMACSHA512(base64(header) + "." + base64(payload), SECRET_KEY)
```

Server signs with secret; verification: same secret re-computes signature, compares. Mismatch = tampered → reject.

### Verify at jwt.io
Paste any JWT → see decoded header + payload + signature verification pane.

### Interview framing
> *"JWT = 3-part token (header + payload + signature) base64-encoded. Payload readable by anyone (don't put secrets); signature prevents tampering. Stateless — server doesn't store sessions; token self-contained. Trade-off: can't revoke before expiry (unless blacklist). Refresh tokens solve revocation (MT28)."*

---

## Core concept 2: HS256/HS512 (symmetric) vs RS256 (asymmetric)

### Symmetric (HS256/HS384/HS512)
- Single secret signs AND verifies
- Fast
- **Only safe for monolith** — sharing secret with verifier services = catastrophic (any compromised service can forge tokens)
- Our MT14 choice

### Asymmetric (RS256/RS384/RS512, ES256/ES384/ES512)
- Key pair: private signs, public verifies
- Slower (RSA/ECC math)
- **Required for microservices** — identity keeps private key secret, publishes public key via JWKS; downstream verifies without ability to forge
- MT31 migration target

### jjwt's auto-algorithm selection

`jjwt.signWith(SecretKey)` picks algorithm based on key size:

| Key size (bytes) | Algorithm |
|---|---|
| 32-47 | HS256 |
| 48-63 | HS384 |
| 64+ | HS512 |

**Our secret** = 64 chars = 64 bytes → jjwt picked **HS512**. Stronger than HS256 (longer HMAC). No code change needed; just happens.

### Explicit override

```java
.signWith(secretKey, Jwts.SIG.HS256)     // force HS256 regardless of key size
```

Useful when matching external spec or saving bytes (HS256 signature shorter than HS512).

### Interview framing
> *"HS256/HS512 symmetric — same secret signs + verifies; only safe for single-service monolith. RS256 asymmetric — private key signs (one service only), public key verifies (anywhere). Microservices require asymmetric: identity issues, catalog verifies with public key fetched via JWKS endpoint. jjwt's `signWith(SecretKey)` auto-selects HS256/384/512 based on key length (≥32/≥48/≥64 bytes). Explicit algorithm via `signWith(key, Jwts.SIG.XXX)` when matching external spec."*

---

## Core concept 3: `jjwt` library

Industry-standard Java JWT library. 3 modular jars:

```xml
<properties>
    <jjwt.version>0.13.0</jjwt.version>
</properties>

<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>            <!-- compile-time API -->
    <version>${jjwt.version}</version>
</dependency>

<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>           <!-- runtime implementation -->
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>

<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>        <!-- JSON serialization backend -->
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>
```

### Why 3 jars

- **api**: your code imports (`Jwts.builder()`, `Claims`, etc.)
- **impl**: runtime implementation (hidden from compile classpath)
- **jackson**: pluggable JSON backend (alternative: `jjwt-gson`)

### `runtime` scope on impl + jackson

Your code imports api only; impl and jackson loaded at runtime via ServiceLoader. Clean separation.

### Not in Spring Boot BOM

jjwt not managed by Spring Boot's parent — must specify version explicitly via property. Keeps upgrade controlled.

---

## Core concept 4: `@ConfigurationProperties` — type-safe grouped config

### Alternative: `@Value` (scattered, error-prone)

```java
@Value("${jwt.secret}") private String secret;
@Value("${jwt.expiration}") private Duration expiration;
@Value("${jwt.issuer}") private String issuer;
```

Downsides:
- Scattered across code
- No validation
- No IDE autocomplete for property names
- No grouping

### `@ConfigurationProperties` + record (type-safe)

```java
@ConfigurationProperties(prefix = "jwt")
@Validated
public record JwtProperties(
    @NotBlank @Size(min = 32) String secret,
    @NotNull Duration expiration,
    @NotBlank String issuer
) {}
```

Benefits:
- Single source of truth for `jwt.*` properties
- Validation at startup (`@Validated` + Jakarta annotations)
- Type-safe (Duration not String — Spring parses "1h"/"30m"/"PT1H")
- IDE autocomplete via `spring-boot-configuration-processor`
- Immutable (record form)

### Activation

```java
@SpringBootApplication
@EnableConfigurationProperties(JwtProperties.class)        // registers JwtProperties as Spring bean
public class IdentityServiceApplication { ... }
```

Alternative: `@Component` on the record itself.

### Interview framing
> *"`@ConfigurationProperties` type-safe alternative to scattered `@Value`. Groups properties under prefix (`jwt.*`), enables Jakarta Bean Validation at startup (`@Validated` + `@NotBlank`/`@Size`/`@NotNull`), supports type conversion (Duration, Period, List<String>). Record form ideal (Java 14+) — immutable, compile-safe. Startup validation = fail-fast: missing JWT secret → app won't boot (surface config bugs early vs runtime NPE later). Spring's own auto-config uses this pattern extensively (`spring.datasource.*`, `spring.jpa.*`)."*

---

## Core concept 5: `@PostConstruct` for derived state

```java
@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private SecretKey secretKey;             // NOT final — initialized post-construction

    @PostConstruct
    private void initKeys() {
        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }
}
```

### Why `@PostConstruct` (not constructor)

- Runs AFTER constructor + all dependencies injected
- Perfect for derived state (secretKey derived from jwtProperties.secret())
- Constructor should be side-effect-free; initialization in @PostConstruct

### Bean lifecycle
```
1. Constructor runs (final fields assigned)
2. All @Autowired/constructor-injected dependencies set
3. @PostConstruct methods run
4. Bean ready
```

### Why `Keys.hmacShaKeyFor`

- Validates key length (≥ 32 bytes for HS256, ≥ 64 for HS512)
- Wraps byte[] as `javax.crypto.SecretKey`
- Jjwt's `signWith` requires SecretKey (not raw bytes)

### Why 32-byte minimum for HS256

HMAC-SHA256 outputs 256 bits (32 bytes). Key should be ≥ hash output size. Shorter = cryptographic weakness. Jjwt enforces via `Keys.hmacShaKeyFor` throwing `WeakKeyException`.

---

## Core concept 6: Repetitive extractors (user's pedagogical choice)

User chose repetitive extractors over generic `<T> T extractClaim(String, Function<Claims, T>)` helper. Trade-off:

**Repetitive (current):**
```java
public String extractSubject(String token) {
    Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
    return claims.getSubject();
}

public Date extractExpiration(String token) {
    Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
    return claims.getExpiration();
}
```

**Pros:** each method standalone + easy to follow flow
**Cons:** 5 lines of duplication per extractor

**Generic (future refactor):**
```java
private <T> T extractClaim(String token, Function<Claims, T> resolver) { ... }
public String extractSubject(String token) { return extractClaim(token, Claims::getSubject); }
```

**Pros:** DRY
**Cons:** indirection obscures flow for new readers

**Refactor trigger:** 3+ extractors → consider generic helper. For MT14 learning phase, repetitive OK.

---

## Core concept 7: `issuer` claim importance

```java
.issuer(jwtProperties.issuer())    // "iss" claim in payload
```

**Why include:**
- Verifier (downstream service — catalog MT12) checks `iss` matches expected issuer to prevent token reuse across untrusted systems
- Standard RFC 7519 registered claim
- Without `iss`, trusted-third-party issuer scenario broken

**Our choice:** `jwt.issuer=identity-service-v2` → appears in every JWT's `iss` claim. Catalog MT12 will configure `expectedIssuer=identity-service-v2` and reject tokens with different `iss`.

### Interview framing
> *"`iss` (issuer) claim identifies who created the JWT. Verifier checks `iss` matches expected issuer to prevent token forgery across trust boundaries. E.g., attacker obtains legitimate JWT from third-party service → tries to reuse at our service → verification fails on `iss` mismatch. Standard RFC 7519 registered claim; always include in production JWTs. Downstream services configure `expectedIssuer` in their JWT verifier to enforce."*

---

## Minimal JWT design decision (industry best practice)

User initially added firstName/lastName claims, then removed per best practice.

### Minimal claims (final — our MT14)
```json
{
    "sub": "mt14@x.com",
    "iss": "identity-service-v2",
    "iat": 1795977425,
    "exp": 1795981025,
    "role": "ROLE_USER"
}
```

Sufficient for:
- `sub` → identify user
- `role` → authorization decisions (hasRole('ADMIN'))
- `exp` → auto-expire
- `iss` → verifier trust check

### Why NOT firstName/lastName in JWT

1. **Bandwidth bloat** — 10K req/sec × 500 extra bytes = 5MB/sec
2. **Stale data** — JWT cached 1 hour; user updates profile → old data in UI
3. **Privacy** — JWTs in logs → PII leak surface
4. **Industry standard** — Netflix/Twitter/GitHub pattern: minimal JWT + `/me` for profile

### `/me` endpoint pattern

Frontend calls `/api/v1/users/me` after login (MT18 adds this) → returns fresh user profile. Called once per session; cached client-side.

Cost: 1 extra round-trip post-login. Benefit: fresh data + smaller tokens + no PII in logs.

---

## File walkthrough

### `pom.xml` additions
See Core concept 3 — 3 jjwt deps + optional configuration-processor for IDE metadata.

### `application-dev.properties` additions
```properties
jwt.secret=superlongsecretcreatedforjwt_flalsdfka_Fklajdflakjf_falksdfkajfalkjf
jwt.expiration=1h
jwt.issuer=identity-service-v2
```

Secret = 64 bytes → triggers HS512 auto-selection.

### `application-prod.properties` additions
```properties
jwt.secret=${JWT_SECRET}
jwt.expiration=1h
jwt.issuer=identity-service-v2
```

Secret via env var in prod; expiration + issuer hardcoded (not sensitive).

### `IdentityServiceApplication.java` update
```java
@SpringBootApplication
@EnableJpaAuditing
@EnableConfigurationProperties(JwtProperties.class)    // NEW — registers JwtProperties as bean
public class IdentityServiceApplication { ... }
```

### `config/JwtProperties.java`
```java
@ConfigurationProperties(prefix = "jwt")
@Validated
public record JwtProperties(
    @NotBlank @Size(min = 32) String secret,
    @NotNull Duration expiration,
    @NotBlank String issuer
) {}
```

### `security/jwt/JwtService.java`
```java
@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private SecretKey secretKey;

    @PostConstruct
    private void initKeys() {
        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String issueToken(UserDetails user) {
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.expiration());
        String role = user.getAuthorities().iterator().next().getAuthority();

        return Jwts.builder()
            .subject(user.getUsername())
            .issuer(jwtProperties.issuer())
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiry))
            .claim("role", role)
            .signWith(secretKey)
            .compact();
    }

    public String extractSubject(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        return claims.getSubject();
    }

    public Date extractExpiration(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        return claims.getExpiration();
    }

    public String extractRole(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        return claims.get("role", String.class);
    }

    public boolean isTokenValid(String token, UserDetails user) {
        String subject = extractSubject(token);
        return subject.equals(user.getUsername());
    }
}
```

**Note:** `issueToken(UserDetails user)` — accepts interface type (minimal coupling; works for any UserDetails impl future). `parseSignedClaims(token)` auto-checks expiration via jjwt (throws `ExpiredJwtException`).

### `AuthServiceImpl.java` update
```java
// OLD
String accessToken = "eyz...";
// NEW
String accessToken = jwtService.issueToken(user);
```

Plus inject JwtService as `final` field via `@RequiredArgsConstructor`.

---

## Verification results

```json
POST /api/v1/auth/login → 200 OK
{
    "accessToken": "eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJtdDE0Zml4QHguY29tIiwiaWF0IjoxNzk1OTc3NDI1LCJpc3MiOiJpZGVudGl0eS1zZXJ2aWNlLXYyIiwiZXhwIjoxNzk1OTgxMDI1LCJyb2xlIjoiUk9MRV9VU0VSIn0.Xk3-signature...",
    "user": { "id": X, "email": "mt14fix@x.com", ... }
}
```

Decoded payload (via Python base64 decode):
```json
{
    "sub": "mt14fix@x.com",
    "iat": 1795977425,
    "iss": "identity-service-v2",
    "exp": 1795981025,
    "role": "ROLE_USER"
}
```

Decoded header: `{"alg":"HS512"}` (jjwt auto-selected based on 64-byte secret).

---

## Done criteria (met)

- [x] 3 jjwt deps in pom + configuration-processor
- [x] JwtProperties record with validation
- [x] application-dev/prod properties
- [x] @EnableConfigurationProperties on main class
- [x] JwtService with initKeys + issueToken + 3 extractors + isTokenValid
- [x] AuthServiceImpl wired with jwtService.issueToken(user)
- [x] Login returns real JWT
- [x] JWT decodes correctly at jwt.io
- [x] `iss` claim present
- [x] Minimal JWT (no firstName/lastName)

---

## Carry-forward nits

- Unused imports (`CustomUserDetails`, `UserEntity`) from commented-out firstName/lastName code
- Commented-out claim lines (firstName/lastName) + CustomUserDetails cast
- Teaching comment block at issueToken top

---

## Common pitfalls (interview + personal)

### Pitfall 1: Secret < 32 bytes
`Keys.hmacShaKeyFor` throws `WeakKeyException`. Validation (`@Size(min=32)`) catches at startup.

### Pitfall 2: Missing `@EnableConfigurationProperties`
`JwtProperties` not registered as bean → NPE when injected.

### Pitfall 3: Hardcoded secret in prod file
Security disaster. Use `${JWT_SECRET}` env var.

### Pitfall 4: Scattered `@Value` instead of `@ConfigurationProperties`
Maintenance nightmare; no validation; no grouping.

### Pitfall 5: Forgetting `@PostConstruct`
SecretKey never initialized → NPE in `signWith(null)`.

### Pitfall 6: Missing `jjwt-impl` + `jjwt-jackson` runtime deps
Runtime `NoClassDefFoundError` — api alone can't execute.

### Pitfall 7: Missing `.issuer(...)` call
`iss` claim absent → downstream services (catalog MT12) reject with issuer mismatch.

### Pitfall 8: firstName/lastName claims (bloat + staleness + PII leak)
Industry anti-pattern. Use minimal JWT + `/me` endpoint for profile.

### Pitfall 9: `UserDetails` parameter + `CustomUserDetails` cast inside
Signature lies; use `CustomUserDetails` parameter directly OR remove dependency.

### Pitfall 10: HS256 vs HS512 confusion
jjwt auto-selects based on key size. Not a bug — longer key = stronger algorithm. Explicit algorithm via `signWith(key, Jwts.SIG.HS256)` if needed.

---

## Source session

- Session date: 2026-11-30
- MT: identity-service-v2 MT14 (JwtService + JwtProperties)
- Files built: `config/JwtProperties.java`, `security/jwt/JwtService.java`
- Files modified: `pom.xml` (jjwt deps), `application-dev.properties`, `application-prod.properties`, `IdentityServiceApplication.java` (@EnableConfigurationProperties), `security/AuthServiceImpl.java` (wire jwtService)
- Related MASTER_PLAN entry: Phase 3, MT14 ✅
- Reference: original identity `config/JwtProperties.java` + `security/jwt/JwtService.java`
