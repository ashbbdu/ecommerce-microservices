# Lesson 4 — `JwtService.issueToken()`: JWT banane ka pura flow

**Context:** Keys loaded (Lesson 3). Ab user login karta hai, hamein JWT banani hai. Yeh lesson har builder method aur har claim explain karti hai.

**Depends on:** Lessons 1-3.

---

## 4.1 Problem

```
Input:  UserDetails user (Spring Security se authenticated)
Output: String (signed JWT, ready to send client)
```

---

## 4.2 Full code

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

---

## 4.3 JWT structure recap

```
Header.Payload.Signature

Header JSON:   { "alg": "RS256", "kid": "identity-key-...", "typ": "JWT" }
Payload JSON:  { "sub": "...", "iss": "...", "iat": ..., "exp": ..., "role": "..." }
Signature:     RSA-signed hash of (Header.Payload), binary, base64url-encoded
```

---

## 4.4 Time setup

```java
Instant now = Instant.now();
Instant expiry = now.plus(jwtProperties.expiration());
```

- `Instant.now()` = current UTC time (nanosecond precision).
- `now.plus(duration)` = adds configured duration (e.g., 1h) → gives expiry.
- Capture BOTH now to avoid microsecond drift between iat/exp calculations.
- **`Instant` not `LocalDateTime`** — UTC always, no timezone bugs across services.

---

## 4.5 Extract role

```java
String role = user.getAuthorities().iterator().next().getAuthority();
```

Steps:
- `getAuthorities()` → `Collection<? extends GrantedAuthority>`.
- `.iterator().next()` → first element (hamare users mein ek hi role).
- `.getAuthority()` → string like `"ROLE_ADMIN"`.

**Simpler alternative:**
```java
String role = user.getAuthorities().stream()
        .map(GrantedAuthority::getAuthority)
        .findFirst()
        .orElseThrow();
```

**Pitfall:** empty authorities → `NoSuchElementException`. Our flow guarantees non-empty.

---

## 4.6 Builder pattern

`Jwts.builder()` is jjwt's fluent builder. Chain method calls, each returns builder. `.compact()` at end finalizes.

---

## 4.7 Header setup (kid)

```java
.header().keyId(jwtProperties.keyId()).and()
```

- `.header()` opens sub-builder for header.
- `.keyId(...)` sets `kid` header field.
- `.and()` closes sub-builder, back to main builder.

**Final header JSON:**
```json
{
  "alg": "RS256",              // auto-added by signWith
  "kid": "identity-key-...",   // we set
  "typ": "JWT"                 // auto-added
}
```

**Why `kid`:** verifiers (catalog) use it to pick matching public key from JWKS cache. Enables zero-downtime rotation.

---

## 4.8 Standard claims — sub, iss

```java
.subject(user.getUsername())
.issuer(jwtProperties.issuer())
```

**`sub` = subject:** who the token represents. `user.getUsername()` returns email.

**`iss` = issuer:** who created the token. `"identity-service"`.

**Why `iss`:** downstream services verify expected issuer ("I only trust identity-service tokens"). Defense in depth beyond signature verification.

---

## 4.9 Timestamp claims — iat, exp

```java
.issuedAt(Date.from(now))
.expiration(Date.from(expiry))
```

- `Date.from(Instant)` — jjwt expects legacy `Date`.
- `iat` logged for debugging / session analytics.
- `exp` enforced by jjwt's `parseSignedClaims()` → `ExpiredJwtException` on verification.

**Why 1h expiry:**
- Stolen token damage window = 1h max.
- Refresh token provides seamless renewal.
- Balance: not too short (UX), not too long (security).

---

## 4.10 Custom claim — role

```java
.claim("role", role)
```

Standard JWT claims don't include role/permissions. `.claim(name, value)` for custom.

**Convention option:** namespace via URI (e.g., `"https://commerce.com/role"`) to avoid cross-system collisions. Overkill for 6-service closed system.

---

## 4.11 Signing step

```java
.signWith(privateKey, Jwts.SIG.RS256)
```

Internal steps:
1. Build header JSON + payload JSON.
2. Base64url encode both, join with `.`.
3. SHA-256 hash the combined string.
4. RSA-sign the hash with private key.
5. Base64url encode signature.

**Why explicit `Jwts.SIG.RS256`:** algorithm pinning prevents **confusion attacks** (attacker sends `alg: HS256` using our public key as HMAC secret). Explicit specification refuses algorithm swaps.

### Interview framing

> *"Algorithm pinning on signing AND verification refuses algorithm confusion attacks. If I didn't pin, an attacker could craft a token with `alg: HS256` and a naive verifier might use our public key (fetched from JWKS) as an HMAC secret — critical early-JWT vulnerability. Explicit `Jwts.SIG.RS256` and `verifyWith(publicKey)` ensure RSA always."*

---

## 4.12 `compact()`

- Finalizes builder.
- Returns the final `header.payload.signature` string (base64url + base64url + base64url, joined by dots).

Example output:
```
eyJhbGciOiJSUzI1NiIsImtpZCI6...  .  eyJzdWIiOiJhbGljZS4uLn0  .  KP5pDcCc8o7...
```

---

## 4.13 Full flow

```
User logs in → correct creds
   ↓
AuthService → jwtService.issueToken(customUserDetails)
   ↓
┌───────────────────────────────────────┐
│ issueToken:                           │
│   1. now, expiry, role                │
│   2. header: kid set                  │
│   3-6. claims: sub/iss/iat/exp/role   │
│   7. signWith(privateKey, RS256)      │
│   8. compact() → string               │
└───────────────────────────────────────┘
   ↓
Returned to AuthService → LoginResponse → Client
```

---

## 4.14 Decoded JWT example

**Header:**
```json
{"alg":"RS256","kid":"identity-key-2026-10-29","typ":"JWT"}
```

**Payload:**
```json
{
  "sub": "alice@example.com",
  "iss": "identity-service",
  "iat": 1730635200,
  "exp": 1730638800,
  "role": "ROLE_ADMIN"
}
```

**Signature:** binary, base64url-encoded, ~256 bytes for 2048-bit RSA.

---

## 4.15 Common pitfalls

1. **Forget `signWith` / `compact`** → broken JWT.
2. **`Jwts.SIG.HS256` with RSA key** → mismatch crash.
3. **No `kid`** → rotation broken.
4. **`LocalDateTime` for timestamps** → timezone bugs.
5. **Long expiry** → stolen token damage window too large.
6. **Secrets in claims** → base64 ≠ encryption. Anyone can decode.
7. **Missing `.and()` after `.header()`** → chain compile error.
8. **Role prefix mismatch** — Spring expects `"ROLE_"`. Downstream `@PreAuthorize("hasRole('ADMIN')")` adds prefix check. Match strictly.

---

## 4.16 Interview Q&A

**Q: What's in the JWT you issue?**
> *"Standard claims — `sub` (user email), `iss` (identity-service), `iat` (issued at), `exp` (expires 1h later). Custom `role` claim. Header has `alg: RS256`, `kid` (which key signed), `typ: JWT`. Signed with RSA private key; downstream services verify with public key from JWKS."*

**Q: Why `kid` in header?**
> *"Key rotation support. During rotation, JWKS publishes multiple public keys. Each JWT embeds `kid` identifying which key signed it. Verifiers match cached public key. Without `kid`, rotation requires trial-and-error or coordinated restart."*

**Q: Why not put rich user info in JWT?**
> *"Claims are base64, not encrypted. Anyone with JWT can decode them. Keep JWT minimal — sub + role. Rich profile goes in authenticated `/users/me` API call. Also JWTs sent on every request; bloat = bandwidth waste."*

**Q: Why `Jwts.SIG.RS256` explicit?**
> *"Algorithm pinning prevents confusion attacks. Without explicit algo, attacker could send `alg: HS256` with our public key used as HMAC secret. Explicit RS256 on sign + `verifyWith(publicKey)` on verify refuses any algorithm swap."*

---

## 4.17 Yaad rakhne wali 8 lines

1. **`Jwts.builder()` + chain + `.compact()`** = assembly pattern.
2. **Standard claims:** `sub`, `iss`, `iat`, `exp` via `.subject()`, `.issuer()`, `.issuedAt()`, `.expiration()`.
3. **Custom claims:** `.claim(name, value)`.
4. **Header `kid`:** `.header().keyId(...).and()`.
5. **Signing:** `.signWith(privateKey, Jwts.SIG.RS256)` — explicit algorithm.
6. **Compact:** final `header.payload.signature` string.
7. **`Instant` for timestamps** — UTC, no timezone issues.
8. **Don't put secrets in claims** — base64 ≠ encryption.

---

## Next

**Lesson 5** — `JwksController`: public key ko JWKS endpoint pe expose karna. Reverse direction of Lesson 3's loading — `RSAPublicKey` → `n`, `e` → JSON. BigInteger sign-byte gotcha. Base64URL encoding.
