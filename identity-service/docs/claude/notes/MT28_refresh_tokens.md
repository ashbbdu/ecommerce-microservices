# MT28 — Refresh Token Flow

## One-line summary
Added a stateful, DB-backed refresh token layer alongside stateless JWT access tokens. Refresh tokens are opaque UUIDs, hashed with SHA-256 before storage, rotated on every use, revocable via the DB. This solves JWT's can't-revoke problem while keeping access-token verification fast and stateless.

---

## Why we need refresh tokens at all

### The JWT access-token problem

Pure JWT auth (what we had after Week 2):
- JWT signed by server, held by client, sent on every request.
- Verification is stateless — no DB hit per request. Fast.
- **But** JWT is self-contained — once issued, server has NO way to revoke it before expiry.

Trade-off cliff:
- Short-lived JWT (5 min) → secure, but user re-logins every 5 min. Terrible UX.
- Long-lived JWT (7 days) → good UX, but a stolen token works for 7 days. Terrible security.

**Neither extreme is acceptable.** Refresh tokens resolve this.

### Two-token solution

| | Access Token (JWT) | Refresh Token (UUID) |
|---|---|---|
| Format | JWT (signed, claims) | Opaque UUID random string |
| Lifetime | Short (1 hour) | Long (7 days) |
| Purpose | Access protected APIs | Get a new access token |
| Verification | Stateless signature check | DB lookup (hashed) |
| Where sent | `Authorization: Bearer <jwt>` on every API call | `POST /auth/refresh` only, occasionally |
| Revocable? | ✗ No | ✓ Yes (flip `revoked=true` in DB) |

**Analogy:** access token = hotel room keycard (short-lived, used often). Refresh token = passport at front desk (long-lived, used only to get a new keycard).

### Why opaque UUID, not JWT, for refresh tokens?

If refresh token were a JWT:
- Self-contained → no DB storage needed BUT no revocation possible.
- Same original problem.

Opaque UUID → forces DB storage → gives us revocation power. **Statefulness is the feature, not the bug.**

### Why hashed in DB, not raw?

**Defense in depth.** If attacker gets a DB dump:
- Raw tokens stored → attacker uses them directly to impersonate users. Catastrophic.
- Hashes stored → SHA-256 is one-way → attacker can't reverse to raw tokens → **dump is useless for impersonation**.

Same reasoning as passwords. Never store secrets usable as-is.

### Why SHA-256 (not BCrypt)?

| | BCrypt | SHA-256 |
|---|---|---|
| Speed | Slow (deliberately) | Fast |
| Deterministic? | ✗ No (random salt) | ✓ Yes |
| DB lookup by hash | O(N) full scan + per-row match | O(1) direct lookup |

BCrypt's slowness exists to defeat brute-force on **weak user-chosen passwords**. Refresh tokens are high-entropy UUIDs — no brute-force threat. SHA-256's speed + determinism is a feature here.

**Interview framing:**
> *"Refresh tokens are high-entropy UUIDs — BCrypt's slow salted hashing isn't needed. SHA-256 is fast, deterministic, and enables O(1) DB lookups by hash. BCrypt would force O(N) full-table scans per refresh request."*

### Why rotation on refresh?

**Rotation = every `/refresh` issues a new refresh token; old one revoked immediately.**

Without rotation:
- Attacker steals refresh token → usable for full 7-day lifetime.

With rotation:
- Attacker steals refresh token → usable until legitimate user next refreshes (minutes to hours).
- Attacker uses stolen token → server rotates it → legitimate user's token becomes invalid → user notices (forced re-login) → **theft detected**.

Advanced systems: on detecting revoked-token reuse, nuke ALL active tokens for that user (forces re-login across devices). We have `revokeAllActiveForUser` repository method ready; not wired yet.

### SHA-256 is one-way — critical mental model

**You cannot un-hash.** Verification works by **re-hashing** incoming raw token and comparing:
```
Store:   rawToken → SHA256 → tokenHash (in DB)
Verify:  incomingRaw → SHA256 → compare with stored tokenHash
```

Determinism (same input → same output) is what makes lookup work.

---

## Architecture — the complete flow

### Login flow (unchanged shape, enhanced output)
```
POST /auth/login { email, password }
    ↓
AuthenticationManager verifies credentials
    ↓
JwtService.issueToken(user)         → access token (JWT, 1h)
RefreshTokenService.issueFor(userId) → refresh token (UUID, 7d) + DB row
    ↓
Response: { accessToken, refreshToken, user }
```

### Refresh flow (new)
```
POST /auth/refresh { refreshToken }
    ↓
RefreshTokenService.validateAndRotate(rawToken)
    ├── Hash incoming token
    ├── Lookup by hash → entity
    ├── Validate: not revoked, not expired
    ├── Mark old entity.revoked = true (dirty-tracked)
    ├── Generate NEW UUID → hash → save new entity
    └── Return RotationResult(userId, newRawToken)
    ↓
Load UserEntity by userId → verify isEnabled
    ↓
JwtService.issueToken(CustomUserDetails) → NEW access token
    ↓
Response: { accessToken, refreshToken }
```

Transaction boundary: `@Transactional` on `RefreshTokenServiceImpl` class → revoke-old + insert-new happen atomically.

---

## File-by-file breakdown with line-level explanation

### 1. `V2__create_refresh_tokens_table.sql` — Flyway migration

```sql
CREATE TABLE refresh_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_refresh_tokens_user_id (user_id),
    INDEX idx_refresh_tokens_expires_at (expires_at)
)
```

| Field | Why |
|---|---|
| `id BIGINT AUTO_INCREMENT` | Surrogate PK — simpler than composite keys for JPA entity. |
| `user_id BIGINT` (plain FK, not entity relation) | Loose coupling — we don't need `@ManyToOne` for refresh-token lookup; we only need the ID. Avoids N+1 and lazy-loading pitfalls. |
| `token_hash VARCHAR(255) UNIQUE` | Stores SHA-256 hex output (64 chars) — 255 is defensive. Unique constraint prevents duplicate hashes (collision would be catastrophic). |
| `expires_at DATETIME(6)` | Server-side expiry check; microsecond precision matches Java's `Instant`. |
| `revoked BOOLEAN DEFAULT FALSE` | Rotation flag. Set `true` on use or admin revoke. |
| `created_at`, `updated_at` | Audit trail (from `BaseEntity`). |
| `ON DELETE CASCADE` on user FK | Delete user → all their refresh tokens vanish. Clean orphan prevention. |
| `INDEX user_id` | Fast lookup for `revokeAllActiveForUser` bulk operations. |
| `INDEX expires_at` | Future cleanup job: `DELETE WHERE expires_at < NOW()`. |

**Why named constraints (`pk_...`, `uk_...`, `fk_...`):** readable error messages in production logs. Generic MySQL names (`refresh_tokens_ibfk_1`) are hostile to debugging.

---

### 2. `RefreshTokenEntity.java` — JPA entity

Key design choices:
- `extends BaseEntity` — inherits `id`, `createdAt`, `updatedAt`, JPA auditing.
- `@NoArgsConstructor(access = PROTECTED)` — JPA requires no-arg constructor, but we don't want callers using it. Protected = JPA proxy subclass can call, our code must use builder.
- `@AllArgsConstructor(access = PRIVATE)` — needed for `@Builder` under the hood; callers forced through builder.
- `@Getter` at class level + `@Setter` **only on `revoked`** — immutability by default, mutation allowed only where the business flow needs it (rotation flips revoked).

Why not `@ManyToOne` for `userId`?
- We only need the FK column for lookup logic.
- `@ManyToOne` with default fetch=EAGER would load the user entity on every refresh-token query. Wasteful.
- `@ManyToOne` with LAZY requires open-session management (`spring.jpa.open-in-view` is already `false` — good).
- Plain `Long userId` keeps the entity flat and the queries fast.

**Column name mapping:** entity field is `expiredAt`, DB column is `expires_at`. Explicit `@Column(name = ...)` bridges the naming styles — camelCase in Java, snake_case in SQL.

---

### 3. `RefreshTokenRepository.java` — JPA repository

```java
public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, Long> {
    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r "
            + "SET r.revoked = true "
            + "WHERE r.userId = :userId "
            + "AND r.revoked = false")
    int revokeAllActiveForUser(@Param("userId") Long userId);
}
```

**`findByTokenHash` — derived query:**
- Spring Data parses method name → generates `SELECT * FROM refresh_tokens WHERE token_hash = ?`.
- Returns `Optional<RefreshTokenEntity>` → forces caller to handle not-found via `orElseThrow`.

**`revokeAllActiveForUser` — bulk JPQL update:**
- `@Modifying` → tells Spring this is NOT a `SELECT`; disables auto-caching of entities, triggers DB flush.
- Without `@Modifying`, Spring would try to parse the UPDATE result as a query result → crash.
- `@Query` with JPQL (uses **entity names** `RefreshTokenEntity`, not table name `refresh_tokens`) — abstracts away SQL dialect.
- Named parameters `:userId` with `@Param("userId")` — safer than positional `?1`, resilient to parameter reordering.
- Returns `int` = number of rows updated (useful for audit logs).

**Why bulk SQL instead of load-each-and-save?**
- `findAll → .forEach(e → e.setRevoked(true)) → saveAll` fires N SELECTs + N UPDATEs.
- Single UPDATE statement = 1 roundtrip, no entity hydration. Fast.

**Not yet wired** — kept for future "detected compromise, nuke everything" scenario.

---

### 4. `RefreshTokenService.java` — interface

```java
public interface RefreshTokenService {
    String issueFor(Long userId);
    RotationResult validateAndRotate(String rawToken);
    record RotationResult(Long userId, String newRefreshToken) {}
}
```

- 2 methods, no checked exceptions → clean API.
- Nested `RotationResult` record — tight coupling to this interface, no need for separate file.
- Returns `String` from `issueFor` → raw token (not hash) for client to store.

**No `JwtService` dependency here.** This service only knows about opaque UUIDs. JWT concerns live in `AuthServiceImpl`.

---

### 5. `RefreshTokenServiceImpl.java` — service impl

```java
@Service
@Transactional
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;
```

- `@Transactional` at class level → every public method runs in a transaction. Default propagation `REQUIRED` → nested `issueFor` from `validateAndRotate` joins the same transaction. Atomic rotation guaranteed.
- `@RequiredArgsConstructor` → Lombok generates constructor with all `final` fields. Spring auto-injects via constructor.

#### `hashSha256(String rawToken)` — private helper

```java
private String hashSha256(String rawToken) {
    try {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hashBytes);
    } catch (NoSuchAlgorithmException e) {
        throw new IllegalStateException("SHA-256 algorithm not available", e);
    }
}
```

Line-by-line:
- `MessageDigest.getInstance("SHA-256")` → factory, returns a stateful hash object.
- `rawToken.getBytes(StandardCharsets.UTF_8)` → **explicit UTF-8** so hash is platform-independent. Default `getBytes()` varies by OS; refuses determinism.
- `digest.digest(bytes)` → computes hash, returns 32-byte array (256 bits).
- `HexFormat.of().formatHex(hashBytes)` → Java 17+ built-in, converts bytes to lowercase hex string (64 chars).
- Catch block → `NoSuchAlgorithmException` is a checked exception, but SHA-256 is **mandatory in every JVM** (per `MessageDigest` javadoc). Can't actually fail. Wrap in `IllegalStateException` so callers aren't forced to handle an impossible scenario. If it ever fires, JVM is broken — not recoverable.

#### `issueFor(Long userId)` — creates and persists a new refresh token

```java
public String issueFor(Long userId) {
    String rawToken = UUID.randomUUID().toString();
    String tokenHash = hashSha256(rawToken);

    RefreshTokenEntity entity = RefreshTokenEntity.builder()
            .userId(userId)
            .tokenHash(tokenHash)
            .expiredAt(Instant.now().plus(jwtProperties.refreshTokenExpiration()))
            .revoked(false)
            .build();

    refreshTokenRepository.save(entity);
    return rawToken;
}
```

Line-by-line:
- `UUID.randomUUID()` → version 4 UUID, 122 bits of entropy. Collision probability negligible.
- `hashSha256(rawToken)` → derives the DB-stored value.
- Builder populates entity:
  - `expiredAt` = now + configured duration (`7d` from properties, auto-parsed to `Duration` of 7 days).
  - `revoked = false` — explicit for readability; primitive default is already false.
- `repository.save(entity)` → within active `@Transactional` → INSERT queued, flushed at commit.
- **Returns `rawToken` (not hash)** — client needs the raw value to send on next `/refresh`. DB has the hash. **Client stays ignorant of our storage format.**

#### `validateAndRotate(String rawToken)` — the money method

```java
public RotationResult validateAndRotate(String rawToken) {
    String tokenHash = hashSha256(rawToken);
    RefreshTokenEntity refreshToken = refreshTokenRepository.findByTokenHash(tokenHash)
            .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));

    if (refreshToken.isRevoked()) {
        throw new InvalidRefreshTokenException("Refresh token already used");
    }

    if (refreshToken.getExpiredAt().isBefore(Instant.now())) {
        throw new InvalidRefreshTokenException("Refresh token expired");
    }

    refreshToken.setRevoked(true);
    String newRawToken = issueFor(refreshToken.getUserId());
    return new RotationResult(refreshToken.getUserId(), newRawToken);
}
```

Line-by-line:
1. **Hash incoming** — never un-hash; always re-hash incoming and compare.
2. **Lookup by hash** → `orElseThrow` with lambda = idiomatic null handling. Generic error message = no info leak to attacker.
3. **Revoked check** — if `true`, the token was already rotated. Someone's trying to reuse it (likely attacker with a stolen old token). Reject.
4. **Expiry check** — `isBefore(now)` → past expiry → reject. 7-day cutoff enforced server-side.
5. **Mutate old entity** → `setRevoked(true)`. No explicit `save()` needed — managed entity + dirty check flushes UPDATE at commit.
6. **Issue new token** → recursive call to `issueFor`. Participates in same transaction. If this fails, old-revoke rolls back too → user can retry.
7. **Return result record** → caller gets both the userId (for JWT minting) and the new raw refresh token (for client response).

**Atomicity guarantee:** entire method is one transaction. Either old-revoke + new-insert both commit, or neither does. Zero chance of orphaned "revoked but no new token" state → user never gets locked out mid-rotation.

**Concurrency note (future enhancement):** two concurrent `/refresh` calls with same token could both pass the `revoked == false` check before either commits. Fix: `@Lock(LockModeType.PESSIMISTIC_WRITE)` on `findByTokenHash` to serialize. Not implemented now; acceptable for single-user load.

---

### 6. `InvalidRefreshTokenException.java` — custom exception

```java
public class InvalidRefreshTokenException extends AuthenticationException {
    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
```

**Why extends `AuthenticationException` (not `RuntimeException`):**
- `GlobalExceptionHandler` already has `@ExceptionHandler(AuthenticationException.class)` → auto 401 response.
- Spring resolves handlers by polymorphism — a parent-class handler catches subclass instances.
- **Zero new handler code needed.** Instant 401 for all invalid refresh scenarios.

**Spring's handler matching rule:** most specific handler wins. If we added `@ExceptionHandler(InvalidRefreshTokenException.class)` later, it would take priority over the generic `AuthenticationException` handler.

---

### 7. `JwtProperties.java` — added `refreshTokenExpiration` field

```java
public record JwtProperties(
        @NotBlank String privateKeyPath,
        @NotBlank String publicKeyPath,
        @NotBlank String keyId,
        @NotNull Duration expiration,
        @NotBlank String issuer,
        @NotNull Duration refreshTokenExpiration
) {}
```

**Why `@NotNull` not `@NotBlank` on `Duration`:**
- `@NotBlank` is for `CharSequence` (String) only — validates null, empty, whitespace. Doesn't apply to Duration.
- Applying `@NotBlank` to a non-String field throws `ConstraintDeclarationException` at startup.
- `@NotNull` is universal — works for any type.

**Rule:**
- String fields → `@NotBlank` (strictest for strings).
- Non-String objects (`Duration`, `Instant`, collections, custom types) → `@NotNull`.
- Numbers → `@Min`, `@Max`, `@Positive`, etc.

**Spring's Duration auto-parsing** — `7d` in properties file becomes `Duration.ofDays(7)` in the record. Formats accepted: `7d`, `1h`, `30m`, `PT168H` (ISO-8601).

---

### 8. `application.properties` — added `jwt.refresh-token-expiration=7d`

Property naming convention: Spring converts kebab-case (`refresh-token-expiration`) → camelCase (`refreshTokenExpiration`) record field via **relaxed binding**. Both work; kebab-case is idiomatic in properties files.

---

### 9. DTOs

#### `RefreshRequest`
```java
public record RefreshRequest(@NotBlank String refreshToken) {}
```

- Single-field record for incoming `/refresh` body.
- `@NotBlank` → auto-400 at controller boundary if client sends null/empty/whitespace.

#### `RefreshResponse`
```java
public record RefreshResponse(String accessToken, String refreshToken) {}
```

- 2-field response. No validation (server controls what it sends).
- **Only tokens, no user info** — refresh is called by an already-logged-in client; they already have user details from login.

#### `LoginResponse` — reshaped
```java
public record LoginResponse(String accessToken, String refreshToken, UserResponse user) {}
```

- Renamed `token` → `accessToken` for clarity (now that two tokens exist).
- Nested `UserResponse` (not flat fields) — cleaner API, better separation.
- `refreshToken` added as the second field — logical pairing with access token.

---

### 10. `AuthServiceImpl.java` — updated login + new refresh

#### `login` additions
```java
String token = jwtService.issueToken(user);                               // access token
String refreshToken = refreshTokenService.issueFor(user.getUser().getId()); // refresh token
return userMapper.toLoginResponse(token, refreshToken, user.getUser());
```

- Login now issues BOTH tokens.
- Order: access first, refresh second (convention; also, if refresh persistence fails, no half-login state because the entire request fails and client retries).

#### `refreshToken(RefreshRequest request)` — new method
```java
RotationResult res = refreshTokenService.validateAndRotate(request.refreshToken());

UserEntity user = userRepository.findById(res.userId())
        .orElseThrow(() -> new InvalidRefreshTokenException("Invalid Refresh Token"));

if (!user.isEnabled()) {
    throw new InvalidRefreshTokenException("User account is disabled");
}

CustomUserDetails userDetails = new CustomUserDetails(user);
String token = jwtService.issueToken(userDetails);
return new RefreshResponse(token, res.newRefreshToken());
```

Line-by-line:
1. **Validate + rotate** → delegates to service. Throws 401 on bad token.
2. **Load user from DB** on every refresh.
   - **Why reload instead of trusting the userId:** user might have been disabled or deleted after the refresh token was issued. Reload gives us fresh state.
   - **Use `InvalidRefreshTokenException`, not `ResourceNotFoundException`** — refresh is auth operation. "User doesn't exist" from refresh perspective is 401 territory, not 404. Also prevents info leak (attackers can't probe which user IDs exist).
3. **Enabled check** — mirrors login's `DisabledException` logic. Admin disabled account → refresh denied → attacker can't extend session.
4. **Wrap in `CustomUserDetails`** — `JwtService.issueToken` expects `UserDetails`. `UserEntity` doesn't implement it; `CustomUserDetails` adapts.
   - **Common bug:** casting `UserEntity` to `UserDetails` directly compiles (because `UserDetails` is an interface) but throws `ClassCastException` at runtime. Must wrap, not cast.
5. **Mint new JWT** — same `JwtService.issueToken` used by login. Signed with the RSA private key from MT31.
6. **Return `RefreshResponse`** — direct constructor; no mapper needed for 2-field DTO.

---

### 11. `AuthController.java` — added `/refresh` endpoint

```java
@PostMapping("/refresh")
public ResponseEntity<RefreshResponse> refresh(@Valid @RequestBody RefreshRequest request) {
    RefreshResponse response = authService.refreshToken(request);
    return ResponseEntity.status(HttpStatus.OK).body(response);
}
```

- Mirrors `/login` structure → consistency.
- `@Valid` triggers `@NotBlank` on request body → 400 before service runs if blank/null.
- No SecurityConfig change needed — `/api/v1/auth/**` already `permitAll()` from MT31.

---

## Security properties achieved

| Threat | Mitigation |
|---|---|
| Stolen access token | Short 1h lifetime limits damage. |
| Stolen refresh token (passive) | Hashed in DB → leaked dump useless. |
| Stolen refresh token (active use) | Rotation on refresh — stolen token has ~1-request window before legitimate user triggers rotation. |
| Replay of already-rotated token | `revoked=true` check → 401. |
| Expired token reuse | `expiresAt < now` check → 401. |
| Admin-disabled account | `isEnabled()` re-check on refresh → 401. |
| Information disclosure | Generic error message ("Invalid refresh token") for all failure modes. |
| Deleted user with live token | DB cascade delete + `findById` not-found on refresh → 401. |

---

## Interview Q&A

**Q: Why not use JWTs for refresh tokens too?**
**A:** JWTs are self-contained — once issued, no revocation possible. The whole point of refresh tokens is server-controlled lifetime management (revoke on logout, admin disable, suspected compromise). Opaque UUIDs stored hashed in the DB give us revocation power. Trade-off: refresh now hits the DB; access tokens stay stateless and fast.

**Q: Why hash refresh tokens with SHA-256 instead of BCrypt?**
**A:** BCrypt's slow salted hashing exists to defeat brute-force on weak user-chosen passwords. Refresh tokens are high-entropy UUIDs — no brute-force threat. SHA-256 is fast, deterministic, and allows O(1) DB lookup by hash. BCrypt would force O(N) full-table scans per refresh request because its random salt breaks determinism.

**Q: Why rotate refresh tokens on every use?**
**A:** Reduces the usable lifetime of a stolen token from 7 days to roughly one request. When the legitimate user next refreshes, their stolen copy becomes revoked. Also enables **theft detection**: if a revoked token is ever reused, that signals compromise, and advanced systems respond by revoking ALL active sessions for that user.

**Q: Why hash the token instead of storing it directly?**
**A:** Defense in depth. If attacker exfiltrates the `refresh_tokens` table (SQL injection, backup leak, insider threat), raw tokens would be directly usable to impersonate users. SHA-256 hashes are one-way — the leaked dump is useless for impersonation. Same reasoning we apply to passwords.

**Q: What happens if the user hits `/refresh` twice concurrently with the same token?**
**A:** Both requests might pass the `revoked == false` check before either commits — a race. The current implementation isn't locked at the row level, so both could succeed, resulting in two active refresh tokens from one. Production fix: `@Lock(PESSIMISTIC_WRITE)` or `SELECT ... FOR UPDATE` to serialize access to the same row. Acceptable at current load; worth adding under high concurrency.

**Q: Why reload the user from DB on every refresh instead of trusting the userId?**
**A:** The user's state may have changed since the refresh token was issued — account disabled, role changed, user deleted. Reloading forces a fresh authorization check. Costs one DB hit; prevents fresh JWTs from being issued to revoked accounts.

**Q: How does your custom `InvalidRefreshTokenException` get a 401 response without an explicit handler?**
**A:** It extends Spring's `AuthenticationException`. The `GlobalExceptionHandler` has `@ExceptionHandler(AuthenticationException.class)` as a catch-all. Spring's handler resolution walks the class hierarchy — the parent-class handler catches all subclass instances. Zero handler code needed. If I later wanted a more specific message, I could add a dedicated `@ExceptionHandler(InvalidRefreshTokenException.class)` and Spring would prefer it (most specific wins).

**Q: Why `@NotNull` not `@NotBlank` on the `Duration` property?**
**A:** `@NotBlank` only validates `CharSequence` types — it checks not-null, not-empty, not-whitespace, which are string-specific concepts. Applying it to a `Duration` field throws `ConstraintDeclarationException` at startup because no validator exists for that combination. `@NotNull` is universal and the correct annotation for any non-String field.

**Q: Why `@Modifying` on the bulk revoke query?**
**A:** `@Query` by default assumes a SELECT and tries to parse the result into entities. `@Modifying` tells Spring this is an UPDATE/DELETE/INSERT, disables entity-result parsing, and ensures the persistence context is flushed before execution and cleared after (so stale cached entities don't shadow the DB change).

**Q: What's the difference between `@ManyToOne` on `UserEntity` vs a plain `Long userId` FK?**
**A:** `@ManyToOne` creates an object relationship, loading the full `UserEntity` whenever the refresh token is queried (EAGER by default, which is expensive). We don't need the user object during refresh-token operations — just the userId for later lookup. Plain `Long userId` keeps queries flat and fast. Trade-off: no automatic JPA navigation; we have to explicitly load the user when needed (which we do in `refresh()`).

---

## Common pitfalls

1. **Casting `UserEntity` to `UserDetails`** — compiles because `UserDetails` is an interface; throws `ClassCastException` at runtime. Must **wrap in `CustomUserDetails`**, not cast.
2. **Missing `isEnabled()` check on refresh** — admin-disabled accounts keep getting fresh JWTs for the refresh token's remaining lifetime. Security hole.
3. **`@NotBlank` on non-String fields** — startup crash with `ConstraintDeclarationException`. Use `@NotNull` for Duration, Instant, collections, custom types.
4. **Both `throws` AND `try-catch` on the same checked exception** — the throws becomes a lie. Pick one: either propagate or wrap-and-swallow. Our SHA-256 helper wraps `NoSuchAlgorithmException` as `IllegalStateException` because SHA-256 can't actually be unavailable on a working JVM.
5. **Not saving the entity in `issueFor`** — easy to miss. Without `repository.save(entity)`, the entity is a transient object; refresh will fail on next lookup because nothing was persisted.
6. **Returning hash instead of raw token to client** — client would send the hash back to `/refresh`, server hashes it again (hash of hash), lookup fails. Always: raw to client, hash to DB.
7. **404 for user-not-found on refresh** — leaks information and is semantically wrong. Use 401 (`InvalidRefreshTokenException`) for consistency with other refresh failure modes.
8. **Trusting userId from refresh token without reload** — stale authorization. User could be disabled or deleted after token issuance; always reload + re-check.
9. **No `@Modifying` on bulk UPDATE query** — Spring parses result as entity list → crash.
10. **Using `getBytes()` without charset** — platform-dependent output, non-deterministic hashes. Always `.getBytes(StandardCharsets.UTF_8)`.

---

## Related files

| File | Role |
|---|---|
| `V2__create_refresh_tokens_table.sql` | DB schema |
| `RefreshTokenEntity` | JPA entity |
| `RefreshTokenRepository` | Derived query + bulk JPQL UPDATE |
| `RefreshTokenService` + `RefreshTokenServiceImpl` | Business logic |
| `InvalidRefreshTokenException` | 401 trigger via polymorphic handler |
| `JwtProperties` + `application.properties` | Config (7d expiration) |
| `RefreshRequest`, `RefreshResponse` | Operation DTOs |
| `LoginResponse` (reshaped) | Now carries access + refresh |
| `UserMapper.toLoginResponse` | Updated signature for 3 params |
| `AuthService` + `AuthServiceImpl` | Login enhanced + new `refreshToken` method |
| `AuthController` | New `POST /auth/refresh` endpoint |
| `GlobalExceptionHandler` | Catches `AuthenticationException` → 401 (polymorphic match) |

---

## Verification commands

```bash
# Full flow — happy path
# 1. Register
curl -X POST http://localhost:8081/api/v1/users/register \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"Pass123!","firstName":"T","lastName":"U"}'

# 2. Admin approve (requires admin token separately)
curl -X POST http://localhost:8081/api/v1/admin/users/{id}/approve \
  -H "Authorization: Bearer <admin-jwt>"

# 3. Login — get access + refresh
curl -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"Pass123!"}'
# Response: { accessToken, refreshToken, user }

# 4. Refresh — should rotate
curl -X POST http://localhost:8081/api/v1/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"<raw-uuid-from-step-3>"}'
# Response: { accessToken (new), refreshToken (new) }

# 5. Reuse old refresh token — should 401
curl -X POST http://localhost:8081/api/v1/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"<SAME old uuid from step 3>"}'
# Expected: 401 Unauthorized

# 6. Garbage refresh — should 401
curl -X POST http://localhost:8081/api/v1/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"not-a-real-token"}'
# Expected: 401 Unauthorized
```

---

## What NOT to memorize

- Exact `MessageDigest.getInstance(...)` / `HexFormat.of()...` API — IDE autocomplete.
- `UUID.randomUUID().toString()` — one-liner, trivially re-derivable.
- Builder method names on entities — `@Builder` is a Lombok convention.
- Flyway migration SQL — standard DDL.

**Memorize:**
- Why opaque UUID (revocation) vs JWT (speed) — the design axis.
- Why SHA-256 + deterministic hash enables O(1) lookup.
- Rotation + revoked-check pair + its theft-detection implication.
- `isEnabled()` re-check on refresh — compliance/security requirement.
- Hash is one-way → re-hash incoming, never un-hash.
- `AuthenticationException` subclass → auto 401 via polymorphic handler.

---

## Deferred for later

- **Concurrent refresh race** → add `@Lock(PESSIMISTIC_WRITE)` under load.
- **Expired-token cleanup job** → scheduled `DELETE WHERE expires_at < NOW()` prevents table bloat.
- **Theft response automation** → on detecting revoked-token reuse, call `revokeAllActiveForUser(userId)` to nuke all sessions. Method already exists in repository; not wired.
- **Logout endpoint** → mark current refresh token revoked. Trivial to add once needed.
- **Device/IP binding** → store user agent + IP with refresh token; reject rotation from a different device. Advanced; adds friction.
