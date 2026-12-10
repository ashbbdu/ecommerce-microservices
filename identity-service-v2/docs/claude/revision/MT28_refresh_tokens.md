# MT28 — Refresh Tokens with Rotation + Reuse Detection (Hinglish)

> **Status:** ✅ Complete (2026-12-08) — First MT of Phase 6 (Advanced)

## Scope

Industry-standard OAuth 2.0 refresh token flow with rotation on every refresh + automatic reuse detection as security signal. Hybrid approach: short-lived stateless JWT access tokens (15 min) + long-lived DB-backed refresh tokens (7 days) hashed via SHA-256.

## Files

- **NEW** `src/main/resources/db/migration/V2__create_refresh_tokens_table.sql` — refresh_tokens table with family lineage
- **NEW** `security/refresh/RefreshTokenEntity.java` — entity with self-referencing parent, user ManyToOne, business methods (isActive/isRevoked/revoke)
- **NEW** `security/refresh/RefreshTokenRepository.java` — JpaRepository with findByTokenHash (YAGNI: no bulk methods until needed)
- **NEW** `security/refresh/RefreshTokenService.java` — interface with issueNew/rotate/revoke
- **NEW** `security/refresh/RefreshTokenServiceImpl.java` — SHA-256 hashing, SecureRandom base64 tokens, rotation + reuse detection
- **NEW** `security/refresh/IssuedRefreshToken.java` — record wrapper (rawToken + entity) returned by issueNew/rotate
- **NEW** `security/refresh/InvalidRefreshTokenException.java` — specific exception for 401 mapping
- **NEW** `security/refresh/dto/RefreshRequest.java` — DTO with @NotBlank validation
- **MODIFY** `config/JwtProperties.java` — added `refreshTokenExpiration` field
- **MODIFY** `application-dev.properties` + `application-prod.properties` — added `jwt.refresh-token-expiration`
- **MODIFY** `security/dto/response/LoginResponse.java` — added `refreshToken` field
- **MODIFY** `user/UserMapper.java` — updated `toLoginResponse` to take refreshToken param
- **MODIFY** `security/AuthService.java` — added `refresh()` + `logout()` methods
- **MODIFY** `security/AuthServiceImpl.java` — injected RefreshTokenService, implemented refresh + logout, updated login
- **MODIFY** `security/AuthController.java` — added `POST /refresh` + `POST /logout` endpoints
- **MODIFY** `common/advice/GlobalExceptionHandler.java` — added InvalidRefreshTokenException handler (401)

## Concepts introduced

### 1. Access token vs refresh token (hybrid stateless/stateful)
- **Access token (JWT)** — self-contained, stateless, short-lived (15 min), sent with every request
- **Refresh token (opaque)** — random 32-byte base64 string, DB-backed, long-lived (7 days), sent only to /refresh endpoint
- Rationale: 90% of requests zero DB hit (access validation), only refresh hits DB → performance + revocability hybrid

### 2. SHA-256 hashing (not BCrypt) for refresh tokens
- Refresh tokens are server-generated with full cryptographic entropy (2^256) — brute-force infeasible regardless of hash speed
- SHA-256 fast (<1ms) vs BCrypt slow (~250ms) — matters at refresh frequency (every 15 min per user)
- BCrypt's slow-by-design is for weak user-chosen passwords; unnecessary for random tokens

### 3. Token rotation + token families (OAuth 2.0 best practice)
- Every refresh call issues NEW token + revokes OLD → limits theft exploitation window
- `family_id` (UUID) groups all tokens from one login session's rotation chain
- `parent_token_id` points to the token that was rotated INTO this one (lineage)
- Fresh login = new family; rotation = same family + new row

### 4. Reuse detection (automatic incident response)
- If revoked token presented to /refresh → ATTACK SIGNAL (legit flow uses current token, not stale)
- Response: 401 "Refresh token reuse detected"
- Future extension (deferred): invalidate entire family on reuse — force attacker + legit user both to re-authenticate, legit user wins via password

### 5. Raw vs hashed asymmetry
- Raw token → sent to client, stored client-side
- Hashed → stored in DB
- DB leak doesn't expose usable tokens (attacker's hash won't match when re-hashed)
- Hash is one-way irreversible — can't reconstruct raw from hash
- Pattern analogous to password hashing but with SHA-256 (fast) instead of BCrypt (slow)

### 6. Self-referencing @ManyToOne entity
- `parent_token_id` → foreign key to same table's `id` column
- Chain terminates at NULL (root tokens from login)
- JPA handles via standard @ManyToOne to own type
- LAZY fetch prevents infinite recursion on load

### 7. `@Transactional` propagation (REQUIRED default)
- Nested service calls join same transaction by default
- Critical for LazyInitializationException prevention — caller's transaction keeps session open for callee's lazy-loaded entities
- Bug caught: `AuthServiceImpl.refresh()` without @Transactional → UserEntity proxy accessed after rotate's transaction closed → LazyInitializationException

### 8. Rotation vs new login — family boundary
- Same family_id = rotation (one session)
- Different family_id = separate login (new session, possibly different device)
- Industry convention for distinguishing "session continuity" from "session boundaries"

## Code highlights

### Rotation flow (core logic)
```java
public IssuedRefreshToken rotate(String rawRefreshToken) {
    String hashedToken = hash(rawRefreshToken);
    String newRawToken = generateRawToken();
    RefreshTokenEntity current = repository.findByTokenHash(hashedToken)
            .orElseThrow(() -> new InvalidRefreshTokenException("Invalid Refresh Token"));

    if (current.isRevoked()) {
        throw new InvalidRefreshTokenException("Refresh token reuse detected");
    }
    if (!current.isActive()) {
        throw new InvalidRefreshTokenException("Refresh token expired");
    }

    RefreshTokenEntity newEntity = RefreshTokenEntity.builder()
            .user(current.getUser())
            .tokenHash(hash(newRawToken))              // NEW token's hash
            .familyId(current.getFamilyId())            // same family (lineage)
            .parent(current)                             // current becomes parent
            .expiresAt(Instant.now().plus(jwtProperties.refreshTokenExpiration()))
            .build();

    RefreshTokenEntity saved = repository.save(newEntity);
    current.revoke();                                    // Hibernate dirty-check flushes

    return new IssuedRefreshToken(newRawToken, saved);
}
```

### Crypto helpers
```java
private String generateRawToken() {
    byte[] bytes = new byte[32];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
}

private String hash(String input) {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
    return HexFormat.of().formatHex(hashBytes);
}
```

## Bugs caught in review (production-grade learning)

### Bug 1 — CHAR vs VARCHAR schema validation mismatch
Initial V2 used `CHAR(36)` and `CHAR(64)` for family_id and token_hash. Hibernate entity's `@Column(length=N)` on String field defaults to VARCHAR → startup validation failed with `Schema-validation: wrong column type encountered`. Fixed by changing migration to VARCHAR. Interview lesson: JPA default mapping is VARCHAR; use CHAR only with explicit `columnDefinition` override, or just use VARCHAR to avoid friction.

### Bug 2 — Flyway immutability for migration edits
Editing V2 after apply → checksum mismatch → Flyway refuses to start. Fixed via `DROP TABLE refresh_tokens; DELETE FROM flyway_schema_history WHERE version='2';` then restart. Production fix would be V3 corrective migration via ALTER TABLE.

### Bug 3 — Rotate: `AUTOINCREMENT` SQLite syntax instead of MySQL `AUTO_INCREMENT`
Typo caught at schema validation. Different DB dialects for auto-increment — MySQL uses underscore.

### Bug 4 — Rotate: `parent_token_id NOT NULL` breaks root tokens
Root tokens (fresh login) have no parent → must be nullable. Fixed by changing to `NULL`.

### Bug 5 — Rotate: double-hashing newRawToken
Initial code `String newRawToken = hash(generateRawToken())` — hashed before storing. Then `.tokenHash(hash(newRawToken))` → double-hash. Client received hash (not raw) → next refresh failed. Fixed by `String newRawToken = generateRawToken()` (no hash wrap).

### Bug 6 — Rotate: wrong parent reference
Initial code `.parent(refreshToken.getParent())` → set parent to grandparent (skips current). Fixed: `.parent(refreshToken)` → current becomes new's parent (correct lineage).

### Bug 7 — Rotate: old token not revoked
Missed `refreshToken.revoke()` call → both old + new active → defeats rotation purpose + breaks reuse detection. Fixed by adding revoke before return.

### Bug 8 — Rotate: returned old raw token to client
Initial `return new IssuedRefreshToken(rawRefreshToken, saved)` → client got OLD token back → infinite loop on next refresh. Fixed to `return new IssuedRefreshToken(newRawToken, saved)`.

### Bug 9 — Check order masked reuse detection
Initial order: `isActive()` first → always fired "Expired" for revoked tokens too (because `isActive()` is composite: `revokedAt == null && expiresAt > now`). Reuse message lost as attack signal. Fixed by checking `isRevoked()` first, then `isActive()`. User correctly noted the functional behavior is equivalent (both return 401) — the fix is observability (specific error message for monitoring/incident detection).

### Bug 10 — ClassCastException in refresh: UserEntity → UserDetails cast
Initial `jwtService.issueToken((UserDetails) user)` — UserEntity doesn't implement UserDetails → runtime ClassCastException. Fixed by wrapping in `new CustomUserDetails(user)` (adapter pattern). Login path works because AuthenticationManager returns actual CustomUserDetails; refresh path doesn't go through it so must manually adapt.

### Bug 11 — LazyInitializationException on refresh
`AuthServiceImpl.refresh()` missing `@Transactional` → `refreshTokenService.rotate()`'s transaction closed before `IssuedRefreshToken.entity().getUser().getRole()` accessed → lazy proxy failed. Fixed by adding `@Transactional` to refresh method → propagates REQUIRED, keeps session open.

### Bug 12 — Logout endpoint path mismatch
Controller originally mapped `/revoke` while instructions said `/logout`. Test calls to `/logout` returned 500 (NoResourceFoundException → caught by Exception.class handler → 500). Fixed by renaming to `/logout`. Industry convention: logout = standard REST, revoke = OAuth 2.0 vocabulary (both valid, pick one, document choice).

## Design decisions (YAGNI vs features)

### IssuedRefreshToken wrapper record
Kept despite earlier YAGNI consideration because:
- Both `issueNew` and `rotate` return same shape (rawToken + entity) — consistent API
- `rotate` genuinely needs user info for caller (AuthService needs to issue new access token from user)
- Without wrapper, callers would need extra DB queries to re-fetch entity

### Minimal repository (only findByTokenHash)
Did NOT add `revokeFamily()` or `revokeAllForUser()` bulk methods — not used by current scope. Will add when MT30 outbox events OR logout-all-devices feature actually needs them.

### Lenient revoke (ifPresent, not orElseThrow)
Logout endpoint silently succeeds for unknown tokens (idempotent per OAuth 2.0 RFC 7009). Alternative strict approach also valid; chose lenient for standard compliance.

## Testing performed

| Test | Expected | Result |
|---|---|---|
| Login | 200 + accessToken + refreshToken + user | ✅ |
| Refresh with valid token | 200 + new tokens, old row revoked, new row created (same family, parent chain) | ✅ |
| Reuse detection (old token after rotation) | 401 "Refresh token reuse detected" | ✅ |
| Garbage token | 401 "Invalid Refresh Token" | ✅ |
| Logout + fresh login | logout revokes; new login creates NEW family | ✅ |

## Interview framing

> *"MT28 implements industry-standard OAuth 2.0 refresh token flow with rotation and automatic reuse detection. Access tokens remain short-lived JWTs (15 min) for stateless validation; refresh tokens are opaque 32-byte SecureRandom base64 strings (256 bits entropy) stored in DB as SHA-256 hashes. Separate token types enable stateful/stateless hybrid — 90% of requests bypass DB (access validation), only refresh hits DB. Rotation on every refresh issues new pair + revokes old, limiting theft exploitation window. Reuse detection: revoked token presented triggers 401 attack signal — future extension would invalidate entire family, forcing both attacker and legit user to re-authenticate (legit user wins via password). Token families (UUID family_id + parent_token_id) group a session's rotation chain for lineage audit and future family-wide invalidation. Fresh login creates new family; rotation preserves family. Transaction propagation: AuthServiceImpl.refresh() needs @Transactional so nested RefreshTokenService's transaction stays open for UserEntity lazy proxy access — classic LazyInitializationException pattern avoided. Expiration policy: 15 min access + 7 day refresh — standard web app; mobile typically 30-90 day refresh. SHA-256 not BCrypt because refresh tokens are already cryptographically random (no password weakness); BCrypt's slow-by-design unnecessary and performance-prohibitive at refresh frequency."*

## Pending enhancements (deferred)

- **Family-wide invalidation on reuse detection** — currently just throws 401, doesn't revoke sibling tokens. Add when reuse-detection metrics show real attacks in production.
- **Logout-all-devices endpoint** — needs `revokeAllForUser()` repo method + controller endpoint. Will add in Phase 7 when user settings UI materializes.
- **Cleanup job for expired/revoked tokens** — scheduled task to purge old rows beyond 30-day audit window. Phase 5 (MT24 revisit) territory.
- **Refresh metrics** — counters for `auth.refresh.success`, `auth.refresh.reuse_detected`, `auth.refresh.expired` tagged with reason. MT24 revisit scope.
- **Rate limiting on /refresh** — prevent brute-force token guessing. MT29 scope.

## Next

**MT29** — Rate limiting on auth endpoints (login, register, refresh). Prevent brute-force attacks. Token bucket algorithm via Bucket4j library + Caffeine cache for per-IP buckets.
