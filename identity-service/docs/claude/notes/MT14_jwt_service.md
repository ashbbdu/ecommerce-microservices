# MT14 — `JwtService` (mint + verify tokens)

## One-line summary
`@Service` wired to `JwtProperties`. Builds a `SecretKey` once in `@PostConstruct`. Mints HS256 tokens with claims (sub, iss, iat, exp, role). Parses + verifies via jjwt 0.12+ API.

---

## What a JWT is

Three Base64URL parts separated by dots: `header.payload.signature`

```
eyJhbGciOiJIUzI1NiJ9  .  eyJzdWIiOiJhc2hAZXg...  .  dSrMPeUMKVjP-...
    HEADER                        PAYLOAD                   SIGNATURE
```

- **Header** — `{"alg":"HS256","typ":"JWT"}`. Base64.
- **Payload** — JSON claims. **Base64, NOT encrypted.** Anyone can decode.
- **Signature** — HMAC-SHA256 of `base64(header).base64(payload)` with the secret.

**Critical:** Base64 ≠ encryption. Never put secrets in claims. Only put non-sensitive info (email, role, timestamps).

---

## HS256 vs RS256

| | HS256 (what we have) | RS256 (future, MT31) |
|---|---|---|
| Key | Shared secret | Public/private key pair |
| Who can sign | Anyone with secret | Only private-key holder |
| Who can verify | Anyone with secret | Anyone with public key |
| Microservice use | Single service signs + verifies | **Many services verify, one signs** |

**Current (identity-service only):** HS256.
**Future (6 services sharing tokens):** RS256 — other services get the public key, can't forge tokens.

**HS256 key length requirement:** 256 bits = 32 bytes minimum. Why `JwtProperties.secret` has `@Size(min = 32)`.

---

## Claims — standard + custom

**Standard (reserved):**
- `sub` (subject) — the identity. For us: email.
- `iss` (issuer) — who minted. For us: `"identity-service"`.
- `iat` (issued at) — Unix epoch seconds.
- `exp` (expiration) — Unix epoch seconds. **Verifier auto-rejects if `exp < now`.**
- `aud` (audience, optional) — intended service list.
- `jti` (JWT ID, optional) — for revocation.

**Custom:** anything else. For us: `role`.

Our token payload:
```json
{
    "sub": "ash@example.com",
    "iss": "identity-service",
    "iat": 1697808000,
    "exp": 1697811600,
    "role": "ROLE_USER"
}
```

---

## jjwt 0.12+ API (not the older `.setSubject` style)

**Build + sign:**
```java
String token = Jwts.builder()
    .subject(email)
    .issuer(issuer)
    .issuedAt(Date.from(now))
    .expiration(Date.from(expiry))
    .claim("role", role)
    .signWith(secretKey)         // algorithm inferred from key length
    .compact();
```

**Parse + verify:**
```java
Claims claims = Jwts.parser()
    .verifyWith(secretKey)
    .build()
    .parseSignedClaims(token)    // throws on tamper/expiry
    .getPayload();
```

---

## Exceptions `parseSignedClaims` throws

All extend `JwtException`:

| Exception | When |
|---|---|
| `ExpiredJwtException` | `exp < now` |
| `MalformedJwtException` | Not three dots, bad base64, malformed JSON |
| `SignatureException` | Signature mismatch (tampering) |
| `UnsupportedJwtException` | Wrong algorithm (`alg: none`) |
| `IllegalArgumentException` | Null/empty token |

**Rule:** JwtService doesn't catch these. The filter (MT16) catches per-branch and decides response.

---

## `SecretKey` built once

```java
@PostConstruct
private void initKey() {
    byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
    this.secretKey = Keys.hmacShaKeyFor(keyBytes);
}
```

Done once at bean init, not per request. `Keys.hmacShaKeyFor(bytes)` validates length and returns a `SecretKey`.

---

## The three public methods

```java
String issueToken(UserDetails user);              // mint
String extractSubject(String token);              // for the filter
boolean isTokenValid(String token, UserDetails user);  // "is this token for this user?"
```

### Why separate `extractSubject` + `isTokenValid` (not fused)?

The filter flow:
1. Call `extractSubject(token)` → get email (and jjwt verifies signature + expiry).
2. Call `userDetailsService.loadUserByUsername(email)` → load UserDetails.
3. Call `isTokenValid(token, user)` → confirm `token.subject == user.username`.

If 1 + 3 were fused, the DB load couldn't happen in between.

### `isTokenValid` trusts jjwt — no manual expiry check

```java
public boolean isTokenValid(String token, UserDetails user) {
    String subject = extractSubject(token);  // throws ExpiredJwtException if expired
    return subject.equals(user.getUsername());
}
```

Writing `expiration.after(new Date())` manually is **dead code** — if expired, `extractSubject` would have thrown first. Trust the library's invariants > mimic them.

---

## The generic `extractClaim` pattern

```java
private <T> T extractClaim(String token, Function<Claims, T> resolver) {
    Claims claims = Jwts.parser()
        .verifyWith(secretKey)
        .build()
        .parseSignedClaims(token)
        .getPayload();
    return resolver.apply(claims);
}

public String extractSubject(String token) {
    return extractClaim(token, Claims::getSubject);
}

public Date extractExpiration(String token) {
    return extractClaim(token, Claims::getExpiration);
}
```

**Three concepts stacked:**
1. `<T>` — generic method, caller fixes T.
2. `Function<Claims, T>` — functional interface; "take Claims, return T."
3. `Claims::getSubject` — method reference; shorthand for `c -> c.getSubject()`.

**Payoff:** parse logic in one place; new extractors are one-liners.

**Alternative we rejected (`extractAllClaims` public):** leaks `Claims` type to callers → every caller imports jjwt → library swap touches every file.

---

## Interview Q&A

**Q: Why HS256 and not RS256?**
**A:** HS256 is right for a single service that signs AND verifies its own tokens. Our identity-service does both. For multi-service (Catalog, Order, Payment verifying tokens), I'd switch to RS256 — those services get the public key and can't forge. We'll do that in MT31 of our plan.

**Q: Why doesn't `isTokenValid` manually check expiration?**
**A:** `parseSignedClaims` already does it — throws `ExpiredJwtException` if `exp < now`. Writing a manual expiration check after is dead code: either the parse already threw, or it succeeded and the expiration is in the future. Trusting the library's invariants is cleaner than mimicking them.

**Q: Why separate `extractSubject` and `isTokenValid`?**
**A:** The filter needs the subject before loading UserDetails. If I fused them, I'd have to load the user BEFORE knowing who the token says they are. Separating lets me parse first, then load, then verify match — order matters.

**Q: What's in a JWT and what's safe to put there?**
**A:** Three parts: header (algo + type), payload (claims, base64 not encrypted), signature (HMAC of header+payload with the secret). Since the payload is only base64-encoded, never put secrets or PII. Safe: email, role, timestamps. Unsafe: password hash, SSN, reset tokens.

---

## Gotchas
- `jwt.expiration=12000` (bare number) → ambiguous, parse fails. Use `1h`, `30m`, `PT1H`.
- Hard-coding `jwt.secret` in `application.properties` → committed secret. Use env var placeholder.
- Catching jjwt exceptions inside `JwtService` → collapses per-exception specificity. Let the filter handle it.
- Build `SecretKey` per request instead of `@PostConstruct` → wasteful; keys are reusable.
