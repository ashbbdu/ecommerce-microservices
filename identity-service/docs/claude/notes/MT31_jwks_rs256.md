# MT31 — JWKS endpoint + HS256 → RS256 switch

> **Status (2026-11-13):** PARTIAL. RS256 switch is live (keys generated, loaded in JwtService, tokens signed with private key + kid header). The `JwksController` and the SecurityConfig permit for `/.well-known/jwks.json` were **removed** and will be rebuilt when revisiting. This note still describes the full intended architecture; use it as the design reference when rewriting.

## One-line summary
Switched JWT signing from HS256 (symmetric, shared secret) to RS256 (asymmetric, RSA key pair). Private key stays in identity-service; public key will be published via `/.well-known/jwks.json` so other services verify tokens without the signing secret.

> **Cleanup pending:** `JwtService.java` still has dead HS256 remnants (`secretKey` field, unused imports, commented blocks, teaching comment block). Shipping code works; cleanup tracked for later. Line references below refer to the **active (RS256) code only**.

---

## Why we did this (the microservice imperative)

### HS256 problem

HS256 is **symmetric** — same secret signs AND verifies.

In a 6-service microservices setup:
- All services need the secret to verify tokens.
- One compromised service → attacker can forge tokens for ALL services.
- Rotating the secret = coordinated 6-service deploy.
- Violates principle of least privilege (verifiers get signing power they don't need).

### RS256 solution

RS256 is **asymmetric** — RSA key pair:
- **Private key** signs. Lives ONLY in identity-service. Never shared.
- **Public key** verifies. Safely distributed to other services via JWKS.
- Compromised downstream service → attacker gets only public key → can verify but NOT forge → safe.
- Rotation = update identity's JWKS; verifiers re-fetch on next request. No coordinated deploy.

**This is why every production microservice system uses asymmetric algorithms** (RS256, ES256, EdDSA).

---

## Core concepts (interview-ready)

### Symmetric vs asymmetric cryptography

| | Symmetric (HS256) | Asymmetric (RS256) |
|---|---|---|
| Keys | ONE (shared secret) | TWO (public + private) |
| Signing | Shared secret | Private key only |
| Verifying | Shared secret | Public key only |
| Secret distribution | Risky — everyone has it | Safe — public key is public |
| Speed | Fast | 100–1000× slower (fine for JWTs — they're small) |
| Trust model | Everyone with key is trusted | Only private-key holder is trusted |

**Rule for microservices:** always asymmetric. HS256 is OK for monoliths.

### RSA basics

- Rivest–Shamir–Adleman, 1977. Industry standard asymmetric algorithm.
- Key sizes: 2048-bit minimum today (4096 for high security). We use 2048.
- Security relies on the **integer factorization problem**: given `n = p × q` (product of two large primes), finding `p` and `q` is computationally hard.
- Trapdoor property: easy forward (multiply), hard reverse (factor).
- `RS256` = RSA signing with SHA-256 hash function.

**Interview framing:**
> *"RS256 uses RSA-2048 with SHA-256. Security relies on the hardness of factoring large composite numbers. Private key stays with the issuer; public key is distributed via JWKS for verification."*

### JWK & JWKS

**JWK (JSON Web Key)** — a single public (or private) key in JSON format.

**JWKS (JSON Web Key Set)** — an **array** of JWKs. Convention URL: `/.well-known/jwks.json` (RFC 8615 — HTTP's standard location for service metadata).

**Response shape:**
```json
{
  "keys": [
    {
      "kty": "RSA",
      "kid": "identity-key-2026-10-29",
      "use": "sig",
      "alg": "RS256",
      "n": "<base64url-encoded modulus>",
      "e": "AQAB"
    }
  ]
}
```

| Field | Meaning |
|---|---|
| `kty` | Key type — `"RSA"`, `"EC"`, `"oct"`. |
| `kid` | Key ID. Must match the `kid` in the JWT header → verifier picks the right key. |
| `use` | Purpose — `"sig"` for signing, `"enc"` for encryption. |
| `alg` | Algorithm — `"RS256"`, `"ES256"`, etc. |
| `n` | RSA modulus (large number, base64url-encoded, unsigned). |
| `e` | RSA public exponent (usually 65537 → `"AQAB"` in base64url). |

**Why keys is an array:** supports rotation. Old + new key co-exist until old-key-signed tokens expire.

### PEM format

**Human-readable wrapper for binary key material.**

```
-----BEGIN PRIVATE KEY-----
MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC...
...
-----END PRIVATE KEY-----
```

- Headers/footers are plain ASCII.
- Body is Base64-encoded binary data (ASN.1 DER-encoded).
- Standards:
  - **PKCS#8** — modern private key format (`-----BEGIN PRIVATE KEY-----`).
  - **X.509 SubjectPublicKeyInfo** — modern public key format (`-----BEGIN PUBLIC KEY-----`).
  - Older PKCS#1 exists (`-----BEGIN RSA PRIVATE KEY-----`); avoid — modern tooling prefers PKCS#8/X.509.

`openssl genpkey -algorithm RSA` produces PKCS#8. `openssl rsa -pubout` produces X.509. Java reads both natively via `PKCS8EncodedKeySpec` and `X509EncodedKeySpec`.

### Base64URL (not plain Base64)

JWT/JWK/JWS use **Base64URL without padding**:
- `+` → `-`, `/` → `_` (URL-safe characters).
- Trailing `=` padding stripped.
- Why: tokens live in URLs, cookies, headers — standard Base64 chars break these.

Java: `Base64.getUrlEncoder().withoutPadding()`.

### BigInteger sign-byte gotcha

`BigInteger.toByteArray()` returns **signed two's-complement** representation. If the high bit of the number is set (common for RSA moduli), Java prepends `0x00` to indicate "positive."

**JWK spec expects unsigned representation.** Must strip the leading zero:
```java
if (bytes.length > 1 && bytes[0] == 0) {
    // strip the leading zero
}
```

Niche but will cause silent verification failures if ignored.

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│  identity-service                                                   │
│                                                                     │
│  keys/private.pem  ─────► JwtService.loadPrivateKey()               │
│                                 │                                   │
│                                 ▼                                   │
│                           issueToken() signs JWT with RS256 + kid   │
│                                 │                                   │
│                                 ▼                                   │
│  keys/public.pem   ─────► JwtService.loadPublicKey()                │
│                                 │              │                    │
│                                 │              ▼                    │
│                                 ▼        JwksController             │
│                           extractClaim()  GET /.well-known/jwks.json│
│                           verifies JWT                              │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
       Issues JWT                     Serves public key
             │                                │
             ▼                                ▼
┌────────────────────┐           ┌────────────────────┐
│  Downstream service│           │  Downstream service│
│  (Catalog/Gateway) │ ◄─ fetches JWKS, caches keys  │
│                    │           │                    │
│  Local verify of   │           │                    │
│  JWT via public key│           │                    │
└────────────────────┘           └────────────────────┘
```

**Zero DB hits for JWT verification** anywhere. Verifiers cache the public key, verify locally. Fast + stateless.

---

## File-by-file breakdown

### 1. `keys/private.pem` + `keys/public.pem` — generated once

**One-time generation command:**
```bash
openssl genpkey -algorithm RSA -out keys/private.pem -pkeyopt rsa_keygen_bits:2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem
```

- `genpkey -algorithm RSA` → PKCS#8 private key (modern format).
- `-pkeyopt rsa_keygen_bits:2048` → 2048-bit key length.
- `openssl rsa -pubout` → extracts public key in X.509 format.

**Both files `.gitignored`.** Private key is a credential — never committed. In production: Vault, AWS Secrets Manager, Kubernetes Secrets, encrypted-at-rest.

Generated ONCE. Never regenerate without a rotation plan (would invalidate all issued tokens signed with the old key).

---

### 2. `application.properties` + `application-dev.properties` — JWT config

**`application.properties` (base, environment-neutral):**
```
jwt.expiration=1h
jwt.refresh-token-expiration=7d
jwt.issuer=identity-service
```

**`application-dev.properties` (dev-only, paths to local files):**
```
jwt.private-key-path=keys/private.pem
jwt.public-key-path=keys/public.pem
jwt.key-id=identity-key-2026-10-29
```

**Why split?**
- Base: lifetime policy + issuer identity — same across environments.
- Dev: filesystem paths — change in prod (`/var/secrets/...` or injected via env).
- Prod will override `jwt.private-key-path` + `jwt.public-key-path` via environment variables or secrets manager.

**Why relative paths work:** Spring Boot runs with CWD = project root. `Paths.get("keys/private.pem")` resolves to `<project>/keys/private.pem`.

**`jwt.key-id`** — human-readable identifier. Date-stamped so rotation history is traceable from the `kid` claim alone.

---

### 3. `JwtProperties.java` — typed config binding

```java
@ConfigurationProperties(prefix = "jwt")
@Validated
public record JwtProperties(
        @NotBlank String privateKeyPath,
        @NotBlank String publicKeyPath,
        @NotBlank String keyId,
        @NotNull Duration expiration,
        @NotBlank String issuer,
        @NotNull Duration refreshTokenExpiration
) {}
```

Line-by-line:

- **`@ConfigurationProperties(prefix = "jwt")`** — Spring binds every `jwt.*` property from `application.properties` to this record. Relaxed binding converts kebab-case `private-key-path` → camelCase `privateKeyPath`.
- **`@Validated`** — turns on bean validation **at startup**, not request time. Any `@NotBlank`/`@NotNull` violation → `ConstraintDeclarationException` → boot fails fast. **Fail-fast on config errors is a feature.**
- **`record`** — immutable, concise, auto-equals/hashCode/toString. No setters means config is frozen after boot.
- **`@NotBlank String ...`** — strings must be non-null, non-empty, non-whitespace.
- **`@NotNull Duration ...`** — Duration is not a String. `@NotBlank` would crash at startup because no validator exists for Duration + @NotBlank. Universal rule: `@NotBlank` for strings only; `@NotNull` for everything else.
- **`Duration` auto-parsing** — Spring converts `1h` / `7d` / `PT168H` to `Duration` automatically. Any `java.time.Duration`-compatible string works.

**Why record vs class?** Immutability + no boilerplate. Records are the right shape for config holders.

---

### 4. `JwtService.java` — the signing/verifying engine

**(active RS256 lines only — dead HS256 remnants ignored)**

#### Fields
```java
@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private PrivateKey privateKey;
    private PublicKey publicKey;
```

- `JwtProperties` injected via Lombok's `@RequiredArgsConstructor` (final field = constructor param).
- `privateKey` / `publicKey` initialized post-construction (not in constructor — PEM files are read after Spring context is up).

#### `@PostConstruct initKeys()`

```java
@PostConstruct
private void initKeys() {
    try {
        this.privateKey = loadPrivateKey(jwtProperties.privateKeyPath());
        this.publicKey = loadPublicKey(jwtProperties.publicKeyPath());
    } catch (Exception e) {
        throw new IllegalStateException("Failed to load RSA keys from PEM files", e);
    }
}
```

- **`@PostConstruct`** — Spring runs this ONCE after dependency injection. Perfect for one-time initialization.
- **Catch `Exception`, wrap in `IllegalStateException`** — if key files are missing or malformed, we want **boot to fail hard** with a clear reason. No point running a JWT service that can't sign.
- **Why not throw in constructor?** `@ConfigurationProperties` isn't guaranteed to be bound before constructor completes. `@PostConstruct` is the safe lifecycle hook.

#### `loadPrivateKey(path)` — PEM → PrivateKey

```java
private PrivateKey loadPrivateKey(String path) throws Exception {
    String content = Files.readString(Paths.get(path));
    String base64 = content
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replaceAll("\\s", "");
    byte[] decoded = Base64.getDecoder().decode(base64);
    PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
    return KeyFactory.getInstance("RSA").generatePrivate(spec);
}
```

Line-by-line:
1. **`Files.readString(Paths.get(path))`** — read entire PEM file as String.
2. **`.replace("-----BEGIN...-----", "")`** — strip ASCII header.
3. **`.replace("-----END...-----", "")`** — strip ASCII footer.
4. **`.replaceAll("\\s", "")`** — strip all whitespace (newlines, spaces). Base64 body is contiguous.
5. **`Base64.getDecoder().decode(base64)`** — base64 → raw bytes (DER-encoded PKCS#8).
6. **`PKCS8EncodedKeySpec`** — tells `KeyFactory` this is PKCS#8 format.
7. **`KeyFactory.getInstance("RSA").generatePrivate(spec)`** — parses DER → `PrivateKey` object.

**`throws Exception`** is acceptable here because the only caller is `initKeys()` which catches it and converts to `IllegalStateException`. Clean boundary.

#### `loadPublicKey(path)` — same pattern, different KeySpec

```java
X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
return KeyFactory.getInstance("RSA").generatePublic(spec);
```

**Why `X509EncodedKeySpec` for public?** Public keys use X.509 SubjectPublicKeyInfo format. `KeyFactory.generatePublic(spec)` parses it.

**Pattern note:** 90% identical to `loadPrivateKey`. Could DRY into a helper, but at 2 variants, direct duplication is clearer. More variants → refactor.

#### `issueToken(UserDetails user)` — JWT signing

```java
public String issueToken(UserDetails user) {
    Instant now = Instant.now();
    Instant expiry = now.plus(jwtProperties.expiration());
    String role = user.getAuthorities().iterator().next().getAuthority();
    return Jwts
            .builder()
            .header().keyId(jwtProperties.keyId()).and()
            .subject(user.getUsername())
            .issuer(jwtProperties.issuer())
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiry))
            .claim("role", role)
            .signWith(privateKey, Jwts.SIG.RS256)
            .compact();
}
```

Line-by-line:
1. **`Instant.now()` + `plus(duration)`** — modern time API. Immutable, timezone-free.
2. **`user.getAuthorities().iterator().next().getAuthority()`** — pulls the single role. Our users have one role; `iterator().next()` is safe. For multi-role, you'd put a list of role strings as a claim.
3. **`Jwts.builder()`** — fluent builder from jjwt library.
4. **`.header().keyId(keyId).and()`** — writes `"kid"` into the JWT header: `{"kid":"identity-key-2026-10-29","alg":"RS256","typ":"JWT"}`. `.and()` returns to the main builder scope.
5. **`.subject(user.getUsername())`** — standard JWT `sub` claim = user's email in our case.
6. **`.issuer(jwtProperties.issuer())`** — standard `iss` claim = `"identity-service"`.
7. **`.issuedAt` / `.expiration`** — standard `iat` and `exp` claims.
8. **`.claim("role", role)`** — custom claim for authorization.
9. **`.signWith(privateKey, Jwts.SIG.RS256)`** — **critical:** signs with the private key, algorithm pinned to RS256.
10. **`.compact()`** — serializes to the final `header.payload.signature` string.

**Why explicit `Jwts.SIG.RS256`?** Prevents **algorithm-confusion attacks**. Without pinning, an attacker could craft a token with `alg: HS256` using the public key as the "shared secret." Early JWT libs fell for this; modern jjwt mitigates, but explicit > implicit always.

#### `extractClaim(String token, Function<Claims, T> resolver)` — DRY helper

```java
private <T> T extractClaim(String token, Function<Claims, T> resolver) {
    Claims claims = Jwts.parser()
            .verifyWith(publicKey)
            .build()
            .parseSignedClaims(token).getPayload();
    return resolver.apply(claims);
}
```

Line-by-line:
1. **Generic `<T>`** — return type is whatever the caller asks for.
2. **`Function<Claims, T> resolver`** — lambda the caller passes to pull one field: `Claims::getSubject`, `Claims::getExpiration`, etc.
3. **`Jwts.parser().verifyWith(publicKey).build()`** — builds a parser bound to the public key. Verification happens inside `parseSignedClaims`.
4. **`.parseSignedClaims(token)`** — three things in one call:
   - Decodes the base64url-encoded parts.
   - **Verifies the signature using the public key.** Throws `JwtException` subclass on tamper/invalid signature.
   - Checks `exp` against now; throws `ExpiredJwtException` if expired.
5. **`.getPayload()`** — returns the `Claims` map (payload portion).
6. **`resolver.apply(claims)`** — runs the lambda, returns whatever it extracted.

**Why `verifyWith(publicKey)` (not private)?** Public key verifies signatures made by the corresponding private key. Only the holder of the private key can sign; anyone with the public key can verify. **Asymmetric magic.**

**Why generic + Function?** DRY. Three downstream methods (`extractSubject`, `extractExpiration`, etc.) share identical parse-and-verify logic — only the "which field to pull" differs. Lambda parameterizes the varying part.

#### `extractSubject` / `extractExpiration` — thin wrappers

```java
public String extractSubject(String token) {
    return extractClaim(token, Claims::getSubject);
}

public Date extractExpiration(String token) {
    return extractClaim(token, Claims::getExpiration);
}
```

Each is a one-liner using the shared helper with a method reference.

#### `isTokenValid(token, user)` — token-user match check

```java
public boolean isTokenValid(String token, UserDetails user) {
    String subject = extractSubject(token);
    return subject.equals(user.getUsername());
}
```

- Extracts `sub` from the token.
- Confirms it matches the current `UserDetails` loaded by the authentication filter.
- **Expiry check is handled inside `extractClaim`** — if expired, `parseSignedClaims` throws, we never reach this comparison.

#### `getPublicKey()` + `getKeyId()` — accessors for `JwksController`

```java
public PublicKey getPublicKey() { return publicKey; }
public String getKeyId() { return jwtProperties.keyId(); }
```

- **No getter for `privateKey`** — critical security property. Private key has NO accessor. Can't be accidentally serialized or exposed. Only `issueToken` uses it internally.
- `JwksController` reads these to build the JWK response.

---

### 5. `JwksController.java` — public key distribution

```java
@RestController
@RequiredArgsConstructor
public class JwksController {

    private final JwtService jwtService;

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> getJwks() {
        RSAPublicKey rsa = (RSAPublicKey) jwtService.getPublicKey();

        Map<String, Object> key = Map.of(
                "kty", "RSA",
                "kid", jwtService.getKeyId(),
                "use", "sig",
                "alg", "RS256",
                "n",   base64UrlUnsigned(rsa.getModulus()),
                "e",   base64UrlUnsigned(rsa.getPublicExponent())
        );

        return Map.of("keys", List.of(key));
    }

    private String base64UrlUnsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] stripped = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, stripped, 0, stripped.length);
            bytes = stripped;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
```

Line-by-line:

#### Class-level
- **`@RestController`** — Spring MVC endpoint, response auto-serialized to JSON (`Map` → `{...}`).
- **`@RequiredArgsConstructor`** — Lombok injects `JwtService` via final-field constructor.
- **No `@RequestMapping` prefix** — this endpoint lives at the **root path** `/.well-known/jwks.json`, not under `/api/v1/...`. The `.well-known` convention (RFC 8615) is HTTP-wide.

#### `getJwks()` method

1. **`(RSAPublicKey) jwtService.getPublicKey()`** — cast generic `PublicKey` → RSA-specific interface. `RSAPublicKey` adds `getModulus()` + `getPublicExponent()`, both returning `BigInteger`. Safe cast because `JwtService.loadPublicKey` always uses `KeyFactory.getInstance("RSA")`.
2. **`Map.of("kty", "RSA", ...)`** — builds the JWK fields. Order: `kty, kid, use, alg, n, e` (conventional per RFC 7517, not required).
3. **`rsa.getModulus()`** → `n`, the RSA modulus (large composite integer).
4. **`rsa.getPublicExponent()`** → `e`, the public exponent (typically 65537).
5. **`Map.of("keys", List.of(key))`** — wraps the single key in the required `keys` array. Jackson serializes to `{"keys":[{...}]}`.

#### `base64UrlUnsigned(BigInteger)` helper

Three operations in order:

1. **`value.toByteArray()`** — `BigInteger` serializes as **signed two's-complement**. For positive numbers whose high bit is set, Java prepends a `0x00` byte to disambiguate sign. (RSA moduli are 2048 bits with the high bit set → **always** gets the extra byte.)
2. **Strip the leading zero** — JWK spec expects **unsigned** representation. Without this strip, verifiers decode `n` as a value with an extra byte, modulus mismatches, signature verification **silently fails**. One of the most classic JWK bugs.
3. **`Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)`** — Base64URL (RFC 4648):
   - `+` → `-`
   - `/` → `_`
   - Trailing `=` padding stripped
   - URL-safe, header-safe.

**Why `System.arraycopy` instead of a stream?** Primitive byte arrays — streams would box each byte. `arraycopy` is a bulk memory copy, fastest option. Micro-optimization, but idiomatic for byte arrays.

**Could also use `Arrays.copyOfRange(bytes, 1, bytes.length)`** — slightly cleaner, same performance. Either works.

---

### 6. `SecurityConfig.java` — permits the JWKS endpoint

**Pending (not yet applied):**
```java
.requestMatchers("/.well-known/jwks.json").permitAll()
```

Place this inside `authorizeHttpRequests` alongside `/actuator/health`.

**Why `permitAll`:** public key is **public by definition** — that's the entire point of asymmetric crypto. The JWKS endpoint must be reachable by any client, authenticated or not, so downstream services can bootstrap verification.

**Information leakage?** Zero. The public key is designed to be published. Keeping it behind auth adds no security — it only breaks the architecture.

---

## Security considerations

1. **Private key never in git.** Added `keys/` to `.gitignore`. Production: Vault / AWS Secrets Manager / K8s Secrets, encrypted at rest.
2. **Key pair generation offline.** Generate on a secure machine; upload private key via secrets manager.
3. **Rotation strategy** (zero-downtime):
   - Generate new key pair with new `kid`.
   - Add new JWK to the JWKS array alongside the old.
   - Start signing new tokens with the new key.
   - After old-token expiration window, remove the old JWK.
   - **No service restart, no coordinated deploy.**
4. **Algorithm pinning** — explicit `Jwts.SIG.RS256` on signing. Prevents `alg: none` and HS/RS confusion attacks.
5. **Key size** — 2048-bit minimum. 4096-bit for highly sensitive systems (slower signing, future-proof).
6. **No getter for `privateKey`** — guaranteed cannot be accidentally serialized or exposed.

---

## Interview Q&A

**Q: Why RS256 over HS256 for microservices?**
**A:** HS256 is symmetric — the signing secret must be shared with every service that verifies tokens. One compromised service compromises all. RS256 is asymmetric — only identity-service holds the private key; others fetch the public key via JWKS and can only verify, not forge. Also makes rotation safer: identity updates its JWKS and verifiers re-fetch on next request — no coordinated multi-service deploy.

**Q: What's JWKS?**
**A:** JSON Web Key Set. A standardized JSON document published at `/.well-known/jwks.json` containing the public keys a service uses to sign tokens. Clients fetch this endpoint, cache the keys, and verify incoming JWTs. Part of OpenID Connect / RFC 7517. Enables key rotation without coordinated deploys.

**Q: Why does your JWT header include a `kid`?**
**A:** Key ID. Supports rotation. When I publish a new key to the JWKS alongside the old one, each token embeds a `kid` identifying which key signed it. Verifier reads the `kid`, looks up the matching key in the JWKS, uses that key to verify. Old tokens still work until they expire; new tokens use the new key.

**Q: How do you handle key rotation safely?**
**A:** Zero-downtime rotation. Generate a new RSA key pair with a new `kid`. Add it to the JWKS endpoint — now TWO keys are published. Start signing new tokens with the new key. The old key stays in JWKS, so old tokens still validate. After the old-token expiration window passes, remove the old key from the JWKS. No service restart.

**Q: What's PKCS#8 vs X.509 in PEM?**
**A:** PKCS#8 is the standard binary encoding for private keys; X.509 (SubjectPublicKeyInfo) for public keys. Both are wrapped in Base64-encoded PEM format with ASCII headers (`-----BEGIN PRIVATE KEY-----` vs `-----BEGIN PUBLIC KEY-----`). Java's `KeyFactory` reads both natively via `PKCS8EncodedKeySpec` and `X509EncodedKeySpec`. In production I'd use a library like Nimbus JOSE JWT to avoid hand-rolling this.

**Q: Why do you strip a leading zero from the BigInteger before Base64-URL-encoding?**
**A:** `BigInteger.toByteArray()` returns a signed two's-complement representation. For positive numbers whose high bit is set — which is always the case for RSA moduli — Java prepends a `0x00` byte to disambiguate sign. The JWK spec expects an unsigned representation. If I didn't strip the leading zero, verifiers would compute a modulus one byte longer than mine, and signature verification would silently fail.

**Q: What's the attack surface difference between HS256 and RS256?**
**A:** HS256 attack surface = every service with the secret. Compromise any = compromise all. RS256 attack surface = only identity-service (private-key holder). Compromise of catalog/order/payment leaks only the public key, which was already public. Isolating signing capability to one service is the key security property.

**Q: Why does `JwtService` have no getter for the private key?**
**A:** Defense in depth. If a getter existed, it could be accidentally invoked in a Jackson-serialized response, a log statement, or a debug endpoint. By exposing only `getPublicKey()` and `getKeyId()`, there is **no code path** by which the private key can leave the process memory. Only `issueToken` uses it internally.

**Q: Why `verifyWith(publicKey)` instead of `verifyWith(secretKey)`?**
**A:** Asymmetric crypto. The private key signed the token; only the corresponding public key can verify the signature. There is no shared secret in RS256 — that's the entire architectural win over HS256.

**Q: Why algorithm pinning on the signing side?**
**A:** Prevents algorithm-confusion attacks. Without pinning, an attacker could send a token with `alg: HS256` and the server might try to verify it using the public key as if it were a shared secret — a known early-days JWT vulnerability. Explicit `Jwts.SIG.RS256` ensures the server only signs/verifies with the expected algorithm.

---

## Common pitfalls

1. **Algorithm confusion attack** — attacker sends `alg: HS256`, uses your PUBLIC key as the "shared secret." Mitigation: explicit `Jwts.SIG.RS256` on `signWith`, and jjwt's `verifyWith(publicKey)` auto-restricts to asymmetric algorithms.
2. **`alg: none` attack** — attacker sets `alg: none` claiming no signature needed. jjwt's `.verifyWith(key)` refuses — classic early-days JWT vulnerability.
3. **BigInteger sign-byte** — forget to strip leading `0x00` → silent verification failures everywhere.
4. **PEM format mismatch** — PKCS#1 instead of PKCS#8. Use `openssl genpkey -algorithm RSA`, NOT `openssl genrsa`.
5. **Committing private key** — add `keys/` to `.gitignore` **before** generating keys. Rotating a compromised key is painful.
6. **Loading keys in constructor** — Spring context may not have bound `@ConfigurationProperties` yet. Use `@PostConstruct`.
7. **Private key getter** — never add one. No `getPrivateKey()` method anywhere.
8. **Return raw `PublicKey` from REST endpoint** — Jackson can't serialize it meaningfully. Must manually extract modulus + exponent into JWK format.
9. **Wrong KeySpec** — using `X509EncodedKeySpec` for private key or `PKCS8EncodedKeySpec` for public key. Each format has its specific spec class.
10. **No `kid` in header** — rotation becomes impossible. Even if you don't rotate yet, include the `kid` so you can later.

---

## Related files

| File | Role |
|---|---|
| `keys/private.pem` + `keys/public.pem` | Key material (gitignored) |
| `application.properties` / `application-dev.properties` | Config: paths, keyId, expiration, issuer |
| `JwtProperties.java` | Typed config binding (`@ConfigurationProperties` + `@Validated`) |
| `JwtService.java` | PEM loading + token signing (RS256) + verification |
| `JwksController.java` | Serves public key at `/.well-known/jwks.json` |
| `SecurityConfig.java` | Permits `/.well-known/jwks.json` publicly (**permit pending**) |
| `JwtAuthenticationFilter.java` | Uses `JwtService.extractSubject` on incoming requests |

---

## Verification commands

```bash
# Generate keys (one-time, offline, secure machine)
openssl genpkey -algorithm RSA -out keys/private.pem -pkeyopt rsa_keygen_bits:2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem

# Boot
mvn spring-boot:run

# Hit the JWKS endpoint — should be reachable without auth
curl http://localhost:8081/.well-known/jwks.json | jq
# Expected:
# {
#   "keys": [{
#     "kty": "RSA",
#     "kid": "identity-key-2026-10-29",
#     "use": "sig",
#     "alg": "RS256",
#     "n": "<long base64url string>",
#     "e": "AQAB"
#   }]
# }

# Login — get an RS256-signed token
curl -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"Pass123!"}'

# Decode the accessToken at https://jwt.io
# Verify in header: "alg":"RS256", "kid" matches the JWKS kid
# Paste the JWKS "n" and "e" into jwt.io's "VERIFY SIGNATURE" box — should show green ✓
```

---

## What NOT to memorize

- Exact `KeyFactory`, `KeySpec`, `Files.readString` API — IDE autocomplete handles it.
- The PEM-to-Key parse boilerplate — reusable snippet, re-derivable.
- `BigInteger.toByteArray()` sign-byte handling — know the concept, not the exact 4-line snippet.
- jjwt builder method names — convention is `Jwts.builder()...` with fluent setters; exact chain is docs.
- `openssl` flags — Google-able; the concept (PKCS#8 for private, X.509 for public) is what matters.

**Memorize instead:**
- Symmetric vs asymmetric trade-offs for microservices.
- JWK field meanings (`kty, kid, use, alg, n, e`).
- Why `kid` enables rotation.
- Why private key has no getter.
- Algorithm pinning as a defense against confusion attacks.
- `/.well-known/` as the HTTP convention for public service metadata.

---

## Known cleanup pending

In `JwtService.java` (shipping, works, but noisy):
- Delete `private SecretKey secretKey;` field (dead).
- Delete unused imports: `Keys`, `SecretKey`, `StandardCharsets`.
- Delete commented-out HS256 `initKey()` block.
- Delete commented `.signWith(secretKey)` / `.verifyWith(secretKey)` lines.
- Move the giant "Step 1 / Step 2 helper explanation" comment block into this note or a separate `MT4_jwt_helpers.md`. Source file should not carry teaching comments.

Non-blocking for MT31 functionality; schedule into a general code-hygiene pass later.

In `SecurityConfig.java`:
- ✅ `.requestMatchers("/.well-known/jwks.json").permitAll()` applied. Required so downstream services can fetch the JWKS endpoint without authentication.
