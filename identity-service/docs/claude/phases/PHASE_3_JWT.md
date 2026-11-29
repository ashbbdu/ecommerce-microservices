# Phase 3 — JWT (MT14 – MT18)

> **Status (as of 2026-10-22):** MT14 ✅, MT15 ✅, MT16a-k in progress, MT17 + MT18 pending.
> **Scope:** `JwtService` → `JwtAuthenticationFilter` skeleton → 11 behavior branches → auth entry point + access denied handler → `/me` endpoint + admin-only approve.
> **Theme of this phase:** Spring Security's filter chain. The *mental model* matters more than the code — the code is small but one wrong line here is a security hole.

This document is a complete reference for every concept, decision, and mistake we hit. Reread before interviews.

---

## Table of contents

1. [MT14 — `JwtService`](#mt14--jwtservice)
2. [MT15 — `JwtAuthenticationFilter` skeleton + `SecurityErrorResponseWriter`](#mt15--jwtauthenticationfilter-skeleton--securityerrorresponsewriter)
3. [**Lessons from the MT15 struggle (critical)**](#lessons-from-the-mt15-struggle-critical)
4. [MT16a-k — the 11 branches (preview)](#mt16a-k--the-11-branches-preview)
5. [MT17 — AuthenticationEntryPoint + AccessDeniedHandler](#mt17--authenticationentrypoint--accessdeniedhandler)
6. [MT18 — `GET /me` + admin-only approve](#mt18--get-me--admin-only-approve)
7. [Phase 3 quiz](#phase-3-quiz-15-questions)
8. [Decisions locked](#decisions-locked)

---

## MT14 — `JwtService`

### What we built
A `@Service` that mints and verifies HS256 JWTs. Dependencies: `JwtProperties` (secret + expiration + issuer). Builds a `SecretKey` once in `@PostConstruct`.

### Three public methods
```java
String issueToken(UserDetails user);
String extractSubject(String token);
boolean isTokenValid(String token, UserDetails user);
```

### Key concepts

**JWT structure (`header.payload.signature`)** — three Base64URL parts separated by dots.
- **Header:** `{"alg":"HS256","typ":"JWT"}` — tells verifiers what algorithm to expect.
- **Payload:** JSON claims — `sub` (subject), `iss` (issuer), `iat` (issued-at), `exp` (expiration), plus custom (`role`).
- **Signature:** HMAC-SHA256 of `base64(header).base64(payload)` with the secret.

**Critical fact:** Payload is Base64, **not encrypted.** Anyone can decode and read a JWT's claims. Only put non-secret information in claims (email, role — yes; passwordHash, PII — never).

**HS256 vs RS256**
| | HS256 (what we have) | RS256 (future — MT31) |
|---|---|---|
| Key type | Shared secret | Public/private key pair |
| Who can sign | Anyone with the secret | Only private-key holder |
| Who can verify | Anyone with the secret | Anyone with public key |
| Use case | Single service signs + verifies | **Many services verify, one signs** |

For microservice architecture (6 services, one identity service), we'll switch to RS256 in MT31 so Catalog/Order/Payment can verify tokens without the signing secret.

**HS256 key length requirement:** 256 bits = 32 bytes minimum. Our `JwtProperties.secret` has `@Size(min = 32)` for this reason. jjwt refuses to sign/verify with a shorter key.

**jjwt 0.12+ API (not the older `.setSubject` style):**
```java
Jwts.builder()
    .subject(email)
    .issuer(issuer)
    .issuedAt(Date.from(now))
    .expiration(Date.from(expiry))
    .claim("role", role)
    .signWith(secretKey)            // algorithm inferred from key length
    .compact();

Jwts.parser()
    .verifyWith(secretKey)
    .build()
    .parseSignedClaims(token)
    .getPayload();                   // Claims object
```

**Exceptions `parseSignedClaims` throws** (all extend `JwtException`):
| Exception | When |
|---|---|
| `ExpiredJwtException` | `exp < now` |
| `MalformedJwtException` | Bad shape, invalid base64, malformed JSON |
| `SignatureException` | Signature mismatch (tampering) |
| `UnsupportedJwtException` | Wrong algorithm (e.g., `alg: none`) |
| `IllegalArgumentException` | Null or empty token |

**Rule:** `JwtService` doesn't catch these. The filter (MT16) catches them per-branch and decides response.

### The generic `extractClaim` pattern — understood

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
```

**Three concepts stacked:**
1. `<T>` → generic method, caller fixes T.
2. `Function<Claims, T>` → functional interface; "take Claims, return T."
3. `Claims::getSubject` → method reference; shorthand for `c -> c.getSubject()`.

**Why this pattern (Option B over inline Option A):**
- Parse logic in one place.
- Public API (`extractSubject`, future `extractExpiration`, `extractRole`) is intent-named — hides jjwt types.
- Adding a new extractor = one line.

**Alternative we rejected (Option C — public `extractClaim`):** leaks `Claims` type to callers. Every caller imports jjwt. Swap libraries later = touch every file.

### `isTokenValid` — trust jjwt, don't re-check expiration

```java
public boolean isTokenValid(String token, UserDetails user) {
    String subject = extractSubject(token);          // throws ExpiredJwtException if expired
    return subject.equals(user.getUsername());
}
```

**Why not re-check expiration?** `parseSignedClaims` already does it. Writing `expiration.after(new Date())` manually is **dead code** — if expired, `extractSubject` would have thrown. Trusting the library's invariants > mimicking them.

### Interview talking points

**Q: Why HS256 and not RS256?**
> "HS256 is right for a single service that signs AND verifies its own tokens. Our monolith identity-service does both. When we go multi-service, we'll switch to RS256 so other services can verify with a public key — the signing secret stays with identity-service."

**Q: Why generic `extractClaim` with Function?**
> "DRY. All extractors share the parse code; only the field they pull from Claims varies. The `Function<Claims, T>` parameter lets me express 'what to pull' as a value. Pays off at 3+ extractors; adds minor complexity at 2."

**Q: Where does your JwtService catch jjwt exceptions?**
> "It doesn't. The filter (`JwtAuthenticationFilter`) catches them per-branch — each exception type maps to a specific 401 message. Centralizing catch-all logic in the service would collapse the branches and lose the specificity my error responses need."

---

## MT15 — `JwtAuthenticationFilter` skeleton + `SecurityErrorResponseWriter`

### What we built
1. `JwtAuthenticationFilter extends OncePerRequestFilter` — pass-through for MT15, 11 branches land in MT16.
2. `SecurityErrorResponseWriter` — writes consistent JSON error payload for filter-level rejections.
3. `SecurityConfig` updates — constructs the filter and inserts it via `addFilterBefore`.

### Where this filter sits in the Spring Security chain

```
Request
  ↓
SecurityContextPersistenceFilter      (no-op for stateless)
  ↓
LogoutFilter
  ↓
UsernamePasswordAuthenticationFilter   ← our filter runs BEFORE this
  ↓
JwtAuthenticationFilter                ← OUR FILTER (populates SecurityContext from JWT)
  ↓
...
  ↓
ExceptionTranslationFilter             (converts auth exceptions to responses)
  ↓
AuthorizationFilter                    (checks authorizeHttpRequests rules)
  ↓
DispatcherServlet → Controller
```

**Why `addFilterBefore(UsernamePasswordAuthenticationFilter.class)`:** by the time `AuthorizationFilter` runs, `SecurityContext` must already contain the authenticated user, or everything 401s. Our filter populates it from the JWT.

### `OncePerRequestFilter` — not raw `Filter`

Two reasons:
1. **Run-once guarantee.** Servlet spec allows filters to re-run via FORWARD/INCLUDE/ASYNC dispatcher types. `OncePerRequestFilter` guarantees exactly one execution per HTTP request.
2. **Cleaner API.** Override `doFilterInternal(HttpServletRequest, HttpServletResponse, FilterChain)` — no manual casts from `ServletRequest`.

### `SecurityErrorResponseWriter` purpose

`@RestControllerAdvice` (your `GlobalExceptionHandler`) only catches exceptions from **controllers**. Filters run **before** controllers. When the filter rejects a request (bad token, expired, etc.), there's no controller for advice to catch exceptions from. **The filter must write the HTTP response itself.**

Without this helper, each of the 11 failure branches in MT16 would repeat ~5 lines of boilerplate (set status, set content type, build ErrorResponse, serialize, write). 55 lines of noise. One helper = one line per branch.

**Design:**
- `@Component` (bean) — writer isn't a filter → no double-registration risk → safe to be a bean → gets Spring's auto-configured `ObjectMapper` injected.
- One method `write(response, HttpStatus, message, path)` — takes `HttpStatus` not `int` so caller can't mismatch value and reason phrase (we hit that bug in MT5).
- Takes `path` as `String` (not `HttpServletRequest`) — writer stays focused on writing; caller passes `request.getRequestURI()`.

---

## Lessons from the MT15 struggle (critical)

**MT15 took three review iterations.** The code is small but the Spring DI model has footguns we tripped on. These lessons are the whole point of this doc.

### Lesson 1 — `@Component` makes a class injectABLE, not inject-capable

**The misconception:** "If `SecurityErrorResponseWriter` has `@Component`, the filter can just call `errorWriter.write(...)` directly."

**Reality:** `@Component` tells Spring to **create one instance** of that class at startup. It does NOT:
- Grant the class access to other beans.
- Give any other class a reference to it.
- Enable auto-injection into fields of non-beans.

**The two sides of DI:**

| Side | Requirement |
|---|---|
| **I want to be injected** (be a dependency) | Be a bean (`@Component` / `@Service` / `@Bean`) |
| **I want to inject something** (receive a dependency) | **ALSO be a bean** — Spring injects into your constructor only when it's the one creating you |

**Both sides must be beans for DI to work.** If a filter isn't a bean, Spring never calls its constructor, never injects anything, and no amount of `@Component` on other classes changes that.

### Lesson 2 — The filter double-registration trap

**Spring Boot auto-configures ALL `Filter` beans in the context into the servlet filter chain.** The servlet filter chain is **separate from** Spring Security's filter chain.

So if `JwtAuthenticationFilter` has `@Component`:
1. Spring Boot sees a `Filter` bean → registers it in the **servlet chain** (runs on every request).
2. `SecurityConfig.addFilterBefore(...)` registers it in the **Spring Security chain** (also runs on every request).

**Result:** filter runs **twice** per request. Token parsed twice. SecurityContext populated twice. Side effects (logging, metrics) double. Debugging is painful because both runs look identical.

### Lesson 3 — Two valid paths, pick one

**Path A — No `@Component` on filter (what we chose):**
- Filter is a plain class.
- `SecurityConfig` holds references to the filter's dependencies (`JwtService`, `UserDetailsService`, `SecurityErrorResponseWriter`).
- Inside `filterChain(...)`: `new JwtAuthenticationFilter(...)` — manual construction.
- `addFilterBefore(jwtFilter, ...)` — registered in Spring Security chain only.
- Filter runs **once** per request.

**Path B — `@Component` on filter + `FilterRegistrationBean(disable)`:**
- Filter is a bean. Spring auto-injects its dependencies.
- `SecurityConfig` injects the filter directly: `private final JwtAuthenticationFilter jwtFilter;`
- **Must** add a `FilterRegistrationBean<JwtAuthenticationFilter>` bean with `setEnabled(false)` to disable servlet-chain auto-registration.
- Filter runs **once** per request (because of the disable bean).

Both work. **Don't mix them.** The MT15 debugging came from accidentally mixing: filter field in SecurityConfig (Path B) + no `@Component` on filter (Path A). Spring couldn't resolve the field → boot failed.

**For a learning project, Path A wins** because:
- Fewer concepts to track (one rule: filter isn't a bean, period).
- `SecurityConfig` is the one place to understand filter composition — no magic.
- Matches reference project (task-management).

### Lesson 4 — The commented-out `addFilterBefore` bug (classic)

Second iteration of MT15, the filter was constructed but the `addFilterBefore` line was commented out:

```java
JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtService, userDetailsService, errorWriter);

http
    .authorizeHttpRequests(auth -> auth.anyRequest().authenticated());
//  .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);   ← dead

return http.build();
```

**App booted happily.** No error — because an unused local variable isn't a compile error. The filter just never ran.

**Lesson:** when the symptom is "I added a filter but it isn't firing," the first check is whether `addFilterBefore` is in the fluent chain **and** points at the correct variable name.

### Lesson 5 — Status/reason mismatch — class of bug to watch

The first attempt at `SecurityErrorResponseWriter` had the method signature:
```java
void writeAuthorized(request, response, int status, String error, String message)
```

Three issues:
- **`int status` + `String error` separately** — caller passes `401` with `"Not Found"` and the error payload becomes inconsistent (we hit this exact bug in MT5 with `HttpStatus.CREATED` on a conflict handler).
- **Method named `writeAuthorized`** — reads like "write a successful auth response," but it writes errors. Misleading method names cost readers 30+ seconds every time they encounter them.
- **`throws Exception`** — too broad; the actual throw is `IOException` only. Narrowed exception types help callers decide what to catch.

**The correct signature:**
```java
void write(HttpServletResponse response, HttpStatus status, String message, String path) throws IOException
```

**Rule:** when you have two values that must stay in sync (status int + reason string), take **one enum** that produces both. Prevents drift at the call site.

### Lesson 6 — The security regression we almost shipped

MT15 iteration 2 had this line:
```java
.requestMatchers("/api/v1/users/**").permitAll()
```

This made every HTTP method on `/api/v1/users/**` public — including `GET /api/v1/users/42` (fetch anyone's profile), `DELETE /api/v1/users/42` (delete anyone). Would have been a critical security hole in prod.

**The fix:** HTTP-method-specific matcher only:
```java
.requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
```

**Rule:** when permitting an endpoint, always specify the HTTP method. `permitAll` on a path pattern is almost always too broad.

### Interview-grade framings from this struggle

**Q: Why doesn't your JWT filter have `@Component`?**
> "To avoid the double-registration trap. Spring Boot auto-configures all `Filter` beans into the servlet filter chain. If I annotated my JWT filter with `@Component`, it would run once there AND once in Spring Security's chain where I register it via `addFilterBefore`. By keeping the filter a plain class and constructing it manually in `SecurityConfig`, it runs exactly once in Spring Security's chain. Alternative is `@Component` + `FilterRegistrationBean` with `setEnabled(false)` — same result, more moving parts."

**Q: Walk me through how your filter gets its dependencies.**
> "`SecurityConfig` is a `@Configuration` class, so Spring creates it with its dependencies auto-injected: `JwtService`, `UserDetailsService`, `SecurityErrorResponseWriter`. Inside its `filterChain` bean method, I manually `new` the filter and pass those three beans to its constructor. Spring's DI only connects beans to beans — my filter isn't a bean, so SecurityConfig is the bridge between the Spring-managed world and the manually-constructed filter."

**Q: Why `OncePerRequestFilter` instead of just implementing `Filter`?**
> "Guaranteed-once semantics. The servlet spec allows filters to re-run via FORWARD/INCLUDE/ASYNC dispatcher types; `OncePerRequestFilter` handles that for me. Also, it unwraps the request/response into `HttpServletRequest`/`HttpServletResponse` typed arguments, so I don't do manual casts."

---

## MT16a-k — the 11 branches (preview)

The filter body (currently `chain.doFilter(request, response);` pass-through) grows one branch at a time. **Each branch is a security decision.** Isolating them lets code review focus on one decision instead of a 150-line auth filter.

| Branch | Scenario | Response |
|---|---|---|
| MT16a | Authorization header null/blank | Pass through (anonymous — AuthorizationFilter handles) |
| MT16b | "Bearer " alone / empty token | 401 "Empty Bearer token" |
| MT16c | Non-Bearer scheme (e.g., Basic) | 401 "Unsupported Authorization scheme" |
| MT16d | `ExpiredJwtException` caught | 401 "Token expired" |
| MT16e | `JwtException` / `IllegalArgumentException` caught | 401 "Invalid token" |
| MT16f | Subject null/blank in valid parsed token | 401 "Invalid JWT subject" |
| MT16g | Expiration policy check (belt-and-suspenders) | 401 "Token expired" |
| MT16h | `UsernameNotFoundException` from UserDetailsService | 401 "User not found" |
| MT16i | Account disabled / locked / expired | 401 account-specific message |
| MT16j | Subject vs `user.getUsername()` mismatch | 401 "Token subject mismatch" |
| MT16k | **Happy path:** set SecurityContext, chain through | *(passes to next filter)* |

**Preview of the general shape:**
```java
protected void doFilterInternal(HttpServletRequest request,
                                 HttpServletResponse response,
                                 FilterChain chain) throws ServletException, IOException {

    String header = request.getHeader("Authorization");

    if (header == null || header.isBlank()) {
        chain.doFilter(request, response);    // MT16a — anonymous, let AuthorizationFilter decide
        return;
    }

    if (!header.startsWith("Bearer ")) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Unsupported Authorization scheme", request.getRequestURI());
        return;    // MT16c — short-circuit
    }

    String token = header.substring(7);
    if (token.isBlank()) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Empty Bearer token", request.getRequestURI());
        return;    // MT16b
    }

    String subject;
    try {
        subject = jwtService.extractSubject(token);
    } catch (ExpiredJwtException e) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Token expired", request.getRequestURI());
        return;    // MT16d
    } catch (JwtException | IllegalArgumentException e) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Invalid token", request.getRequestURI());
        return;    // MT16e
    }

    // ... MT16f-j
    // ... MT16k: populate SecurityContext + chain.doFilter(request, response);
}
```

**Order matters.** The branches are deliberately layered from cheapest check (header present?) to most expensive (DB lookup).

---

## MT17 — AuthenticationEntryPoint + AccessDeniedHandler

### What it does

Covers the OTHER 401 case that our filter doesn't handle: **authenticated users accessing a protected endpoint WITHOUT our filter ever intercepting a token.** For example, requesting `/api/v1/users/42` without any Authorization header. The filter passes through (MT16a — no header = anonymous), then Spring Security's `AuthorizationFilter` rejects it. We need to format THAT 401 using the same `ErrorResponse` shape.

- `AuthenticationEntryPoint` → called when the request has no (or anonymous) auth and hits a protected endpoint → **401**.
- `AccessDeniedHandler` → called when the request IS authenticated but lacks the required authority (e.g., non-admin hits admin endpoint) → **403**.

Both reuse `SecurityErrorResponseWriter` → one consistent JSON shape across all security rejections.

### Wiring in `SecurityConfig`
```java
.exceptionHandling(e -> e
    .authenticationEntryPoint((req, res, ex) ->
        errorWriter.write(res, HttpStatus.UNAUTHORIZED, "Authentication required", req.getRequestURI()))
    .accessDeniedHandler((req, res, ex) ->
        errorWriter.write(res, HttpStatus.FORBIDDEN, "You do not have permission to access this resource", req.getRequestURI()))
)
```

---

## MT18 — `GET /me` + admin-only approve

### `GET /api/v1/users/me`
Returns the authenticated user's profile. Uses `@AuthenticationPrincipal CustomUserDetails principal` — Spring Security injects the principal set by our filter in MT16k.

```java
@GetMapping("/me")
public UserResponse getMe(@AuthenticationPrincipal CustomUserDetails principal) {
    return userMapper.toResponse(principal.getUser());
}
```

This is why `CustomUserDetails` has `getUser()` — exposes the underlying entity so the controller can avoid re-querying by email.

### Admin-only approve endpoint
```java
@PreAuthorize("hasRole('ADMIN')")
@PutMapping("/{id}/approve")
public UserResponse approve(@PathVariable Long id) { ... }
```

Needs:
- `@EnableMethodSecurity` on `SecurityConfig` (so `@PreAuthorize` activates).
- Our `ROLE_` prefix convention from CustomUserDetails pays off here — `hasRole('ADMIN')` matches `ROLE_ADMIN`.

---

## Phase 3 quiz (15 questions)

Self-test. Target: 12/15. Below = re-read the relevant section.

1. What are the three parts of a JWT and which part contains the signature?
2. Why is a JWT's payload NOT encrypted? What's the implication for what you store in it?
3. Why does jjwt require your `JwtProperties.secret` to be ≥ 32 characters?
4. Difference between HS256 and RS256. Which is right for a multi-service architecture?
5. In `JwtService.extractClaim`, what does `<T> T extractClaim(..., Function<Claims, T> resolver)` mean? Walk through generics + functional interfaces.
6. Why doesn't `isTokenValid` manually check expiration?
7. In what order does Spring Security invoke filters? Where does `JwtAuthenticationFilter` sit?
8. Why does your JWT filter NOT have `@Component`?
9. Describe the "double-registration trap" that happens if a Spring Security filter is annotated `@Component` without a `FilterRegistrationBean(disable)`.
10. In Path A, how does `JwtAuthenticationFilter` get its dependencies if it's not a bean?
11. Why does `SecurityErrorResponseWriter` have `@Component` while `JwtAuthenticationFilter` does not? (Hint: one is a filter, one isn't.)
12. Why is `OncePerRequestFilter` preferred over raw `Filter`?
13. Why does the writer method take `HttpStatus` instead of `int status` + `String reasonPhrase`?
14. Explain what `AuthenticationEntryPoint` handles vs what the JWT filter's own branches handle.
15. What does `addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class)` do and why that specific "before"?

---

## Decisions locked

- **Path A** (no `@Component` on `JwtAuthenticationFilter`; manual construction in `SecurityConfig`).
- `SecurityErrorResponseWriter` is `@Component` with a single `write(HttpStatus, ...)` method serving both 401 and 403 cases.
- JWT algorithm: **HS256** for Phase 3. Will switch to **RS256** in MT31 (microservice citizenship) once other services need to verify.
- Expiration policy: `jwt.expiration=1h` for now. Will revisit with refresh tokens in MT28.
- Role claim added at mint, consumed at authorization time via `ROLE_` prefix convention.
- `JwtService` does NOT catch jjwt exceptions — the filter catches each type per-branch for specific messages.

---

## What makes Phase 3 harder than Phase 2

Phase 2 was mostly plumbing — DTOs, repos, service, controller. Each file was independent. Phase 3 is **composition** — a filter interacts with Spring Security's chain, Spring Boot's filter auto-config, your `UserDetailsService`, your `JwtService`, your `SecurityErrorResponseWriter`, AND `SecurityContextHolder`. The error modes are rarely compile errors — they're subtle runtime behaviors (filter not running, filter running twice, 500 instead of 401, inconsistent JSON shapes).

**Mental model to carry forward:** when something behaves wrong in Spring Security, don't look at the filter's logic. Look at **where it sits in the chain**, **whether it's actually registered**, **whether it's registered twice**, and **whether its dependencies are actually injected**. That's 90% of Spring Security bugs.
