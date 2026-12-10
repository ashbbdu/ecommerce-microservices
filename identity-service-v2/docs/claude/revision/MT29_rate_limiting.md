# MT29 — Rate Limiting (Token Bucket per IP per Endpoint)

> **Status:** ✅ Code complete (2026-12-09) — Second MT of Phase 6 (Advanced). Pending end-user runtime verification.

## Scope

Brute-force + spam defense on auth-sensitive POST endpoints via per-IP token bucket rate limiting. Three endpoints protected with independent limits: `/api/v1/auth/login`, `/api/v1/users/register`, `/api/v1/auth/refresh`. 429 Too Many Requests response with `Retry-After` header when limits hit.

## Files

- **MODIFY** `pom.xml` — added `com.bucket4j:bucket4j_jdk17-core:8.23.0` + `com.github.ben-manes.caffeine:caffeine:3.3.1`
- **MODIFY** `application-dev.properties` + `application-prod.properties` — added 9 `rate-limit.*` properties
- **MODIFY** `IdentityServiceApplication.java` — registered `RateLimitProperties.class` in `@EnableConfigurationProperties`
- **NEW** `common/ratelimit/RateLimitProperties.java` — nested record with `@Validated` + `@NotNull @Min(1) Integer` fields
- **NEW** `common/ratelimit/BucketRegistry.java` — Caffeine-backed IP → Bucket storage per endpoint
- **NEW** `common/ratelimit/RateLimitFilter.java` — servlet filter at HIGHEST_PRECEDENCE+10 ordering

## Concepts introduced

### 1. Token bucket algorithm — 3 knobs
- **capacity** — max tokens bucket can hold at any instant (burst size)
- **refillTokens** — how many tokens added per refill event
- **refillDuration** — how often refill happens
- Effective rate = refillTokens / refillDuration; burst allowance = capacity

### 2. Per-endpoint limits (tuned by legitimate usage pattern)
| Endpoint | Capacity | Refill | Rationale |
|---|---|---|---|
| login | 5/min | 5/min | Legit users rare; brute-force defense |
| register | 3/hour | 3/hour | Prevents mass signup spam |
| refresh | 20/min | 20/min | Legit clients refresh often; token-guess DoS defense |

### 3. Per-IP bucketing (not per-user)
- Per-user limit = useless against credential stuffing (attackers rotate usernames)
- Per-IP limit = each source IP throttled regardless of account target
- Hybrid (per-IP + per-user) is Phase 9+ enhancement

### 4. Bucket4j + Caffeine composition
- Bucket4j = token bucket algorithm (thread-safe counting, deduction, refill)
- Caffeine = fast in-memory cache (IP → Bucket mapping, LRU eviction)
- Separation of concerns: library each for one well-solved problem
- `cache.get(key, mappingFunction)` atomic get-or-create prevents duplicate bucket creation under concurrency

### 5. `refillGreedy` vs `refillIntervally`
- Greedy: tokens trickle in smoothly over duration (1 every 12s for 5/min)
- Intervally: whole batch added at interval boundary (bursty)
- We use greedy — smoother behavior, no "end of minute" spike

### 6. Filter ordering
- `CorrelationIdFilter` = `Ordered.HIGHEST_PRECEDENCE` (MT23)
- `RateLimitFilter` = `Ordered.HIGHEST_PRECEDENCE + 10` (MT29) — runs right after correlation ID
- `JwtAuthenticationFilter` = Spring Security's chain (later)
- Rate limit runs BEFORE JWT validation to reject early — saves CPU on throttled requests

### 7. 429 Too Many Requests + Retry-After header
- RFC 6585 status code specifically for rate limiting
- `Retry-After` header tells well-behaved clients when to retry
- Reuses `SecurityErrorResponseWriter` (MT15) for JSON body consistency with other error layers

### 8. `tryConsumeAndReturnRemaining(1)` → `ConsumptionProbe`
- Returns richer info than plain `tryConsume(1)` (just bool)
- `probe.isConsumed()` — allowed?
- `probe.getNanosToWaitForRefill()` — exact nanos until next token available
- Convert nanos → seconds → Retry-After header

### 9. Caffeine memory bounds
- `maximumSize(10_000)` — max 10K distinct IPs tracked per cache
- `expireAfterAccess(1 hour)` — unused buckets evicted after 1h
- Both bounds prevent OOM from IP rotation attacks

### 10. Fail-fast configuration validation
- `@Validated` on `RateLimitProperties` triggers Jakarta validation
- `Integer` wrapper (not primitive int) — `@NotNull` can catch missing config
- Primitive `int` silently defaults to 0 → zero-capacity bucket → every request blocked silently (worse than crashing)
- Interview takeaway: config records should use wrapper types + validation for fail-fast behavior

## Code highlights

### Filter main logic
```java
Bucket bucket = selectBucket(request);   // null = not rate-limited URI, pass-through
if (bucket == null) {
    filterChain.doFilter(request, response);
    return;
}

ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
if (probe.isConsumed()) {
    filterChain.doFilter(request, response);
    return;
}

long retryAfterSeconds = Math.max(1L,
        TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
errorResponseWriter.write(response, HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded. Try again later.", request.getRequestURI());
```

### Bucket creation
```java
Bandwidth bandwidth = Bandwidth.builder()
        .capacity(config.capacity())
        .refillGreedy(config.refillTokens(), config.refillDuration())
        .build();
Bucket bucket = Bucket.builder()
        .addLimit(bandwidth)
        .build();
```

## Bugs caught / design decisions during implementation

### Decision 1 — Package choice
RateLimitProperties initially at `config/ratelimit/`, moved to `common/ratelimit/` for co-location with filter and registry. Rate limiting is cross-cutting infrastructure, not pure config; `common/` package aligns semantically.

### Bug 1 — Flat vs nested record structure
Initial draft had flat fields (`loginCapacity`, `registerCapacity`, etc.) with `String` types. Fixed to nested `Limit` inner record so Spring Boot binds `rate-limit.login.*` to `login.capacity()` naturally.

### Bug 2 — Primitive int silent default
Initial record used `int capacity`. When `rate-limit.register.capacity` was commented out, Spring Boot silently defaulted to 0 (primitive default) instead of failing. Zero-capacity bucket blocks all requests → silent misconfig. Fixed by switching to `Integer` wrapper + `@NotNull @Min(1)` validation annotations + `@Validated` on outer record.

### Bug 3 — Missing `@Validated` annotation
Validation annotations present on fields but class-level `@Validated` missing → Spring ignored all validation → still silent defaults. Added `@Validated`, confirmed startup now fails loudly when any property missing.

### Design 4 — 3 separate caches per endpoint
Could have used single cache with compound key (`"login:192.168.1.100"`). Chose 3 caches for cleaner API (each `getXxxBucket(ip)` method encapsulates which config to use) and prevents prefix-concat bugs.

### Design 5 — Deferred X-Forwarded-For parsing
Using `request.getRemoteAddr()` directly. Correct for direct connections but returns proxy IP behind load balancers. Deferred proper X-Forwarded-For parsing with trusted-proxy allowlist to Phase 9 operability. Documented in filter javadoc.

### Design 6 — POST-only filtering
`selectBucket` returns null for non-POST methods. Prevents rate-limiting Swagger UI preflight OPTIONS requests + GET health checks. Rate-limit endpoints are all POST.

### Design 7 — `refillGreedy` over `refillIntervally`
Greedy = continuous smooth refill (no "all 5 tokens arrive at minute boundary" bursts). Smoother UX for legitimate clients; same effective rate for attackers.

## Testing plan (pending end-user runtime verification)

### Test 1 — Normal usage within limit
```bash
for i in 1 2 3 4 5; do
  curl -s -o /dev/null -w "Request $i: %{http_code}\n" \
    -X POST http://localhost:8081/api/v1/auth/login \
    -H "Content-Type: application/json" \
    -d '{"email":"fake@test.com","password":"wrong"}'
done
```
**Expected:** 5 responses all 401 (login fail, within rate limit)

### Test 2 — 6th request rate-limited
After 5 rapid attempts, 6th should return 429 with Retry-After header and JSON body.

### Test 3 — Different endpoint independent
Register should still work even if login is rate-limited (separate cache).

### Test 4 — Refill after 1 min
`sleep 61` then retry login → should allow again.

### Test 5 — Non-POST bypass
GET requests to any URI should pass through regardless of bucket state.

## Interview framing

> *"MT29 implements per-IP token bucket rate limiting via Bucket4j (algorithm) + Caffeine (storage). Three Caffeine caches (login, register, refresh) prevent cross-endpoint throttling interference. Lazy bucket creation via `cache.get(key, mappingFunction)` — atomic under concurrency. Filter at `HIGHEST_PRECEDENCE + 10` runs right after correlation ID filter, BEFORE JWT validation — early rejection saves CPU on throttled requests. 429 response with `Retry-After` header per RFC 6585; reuses SecurityErrorResponseWriter for JSON body consistency. Per-endpoint limits tuned by usage pattern: register 3/hour (anti-spam strict), login 5/min (brute-force defense with retry allowance for typos), refresh 20/min (loose for legit frequent use). Caffeine's maximumSize(10K) + expireAfterAccess(1h) bounds memory against IP rotation attacks. Fail-fast config validation: Integer wrapper + @NotNull + @Validated catches missing properties at startup — primitive int would silently default to 0 (zero-capacity bucket, silent misconfig). Deferred to Phase 9: X-Forwarded-For parsing for load-balanced deployments (currently request.getRemoteAddr() only correct for direct connections), Redis-backed distributed Bucket4j for multi-instance consistency, hybrid per-IP + per-user limits for distributed-attack detection, metrics on rate.limit.hit counter tagged by endpoint."*

## Pending enhancements (deferred)

- **X-Forwarded-For parsing** — trusted-proxy allowlist for correct client IP behind load balancers (Phase 9)
- **Redis-backed Bucket4j** — multi-instance deployment consistency (Phase 9)
- **Per-user limit layer** — hybrid per-IP + per-user for distributed attack detection (Phase 9+)
- **Metrics integration** — `rate.limit.hit` counter tagged by endpoint (MT24 revisit)
- **Admin IP whitelist** — bypass rate limits for ops team IPs
- **Dynamic limit adjustment** — API to tune limits at runtime via actuator

## Next

**MT31** — RS256 + JWKS (skipping MT30 outbox which deferred to Phase 7 alongside order-service). RS256 asymmetric JWT signing + `/.well-known/jwks.json` endpoint enables product-service in Phase 7 to verify tokens without sharing identity's private key. Foundation for cross-service auth architecture.
