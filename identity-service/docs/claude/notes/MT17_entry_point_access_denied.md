# MT17 — `AuthenticationEntryPoint` + `AccessDeniedHandler`

## One-line summary
Our JWT filter handles 401s for bad tokens. Spring Security handles 401s for **missing** tokens (via `AuthenticationEntryPoint`) and 403s for **insufficient permissions** (via `AccessDeniedHandler`). Wire our `SecurityErrorResponseWriter` into both so EVERY security rejection — from any source — returns the same clean JSON shape.

---

## The two gaps our filter doesn't cover

### Gap 1 — No token on a protected endpoint

```
curl http://localhost:8081/api/v1/users/1
# (no Authorization header)
```

Flow:
1. Our filter → MT16a matches (null header) → `filterChain.doFilter(request, response)` — passes through.
2. Spring Security's `AuthorizationFilter` runs → sees `/api/v1/users/1` requires `authenticated()` → `SecurityContext` is empty → throws.
3. **`ExceptionTranslationFilter`** catches the throw → delegates to **`AuthenticationEntryPoint`**.
4. **Default** `AuthenticationEntryPoint` writes an empty-body 401 (or 403, depending on config). Not our clean JSON.

We never see this in our filter. **The rejection happens in Spring Security's own code.** But we still want the response body to look like all our other errors.

### Gap 2 — Authenticated user without the required role

```
# A regular user tries to hit an admin-only endpoint (coming in MT18)
curl /api/v1/users/42/approve -H "Authorization: Bearer <USER_TOKEN>"
```

Flow:
1. Our filter → all 11 checks pass → `SecurityContext` populated with `ROLE_USER`.
2. `AuthorizationFilter` sees the method is `@PreAuthorize("hasRole('ADMIN')")` → user has `ROLE_USER` not `ROLE_ADMIN` → throws.
3. `ExceptionTranslationFilter` catches → delegates to **`AccessDeniedHandler`**.
4. Default handler returns an empty-body 403.

Same problem: client gets an ugly empty response instead of our structured ErrorResponse.

---

## The fix — one lambda each

In `SecurityConfig.filterChain`, add an `exceptionHandling` block:

```java
.exceptionHandling(e -> e
    .authenticationEntryPoint((req, res, ex) ->
        errorWriter.write(res, HttpStatus.UNAUTHORIZED,
                          "Authentication required",
                          req.getRequestURI()))
    .accessDeniedHandler((req, res, ex) ->
        errorWriter.write(res, HttpStatus.FORBIDDEN,
                          "You do not have permission to access this resource",
                          req.getRequestURI()))
)
```

**Both lambdas call `errorWriter.write`** — the exact same writer our JWT filter uses. Same JSON shape, same `ErrorResponse` record, same OpenAPI schema.

---

## Line-by-line walkthrough

### `.exceptionHandling(e -> e...)`

**What it is:** a configurer on `HttpSecurity` that lets you customize how Spring Security handles auth failures that bubble up from `AuthorizationFilter` and friends.

**The lambda parameter `e`:** an `ExceptionHandlingConfigurer<HttpSecurity>`. On it we chain two sub-configurers.

### `.authenticationEntryPoint((req, res, ex) -> ...)`

**What it is:** registers a custom `AuthenticationEntryPoint` — the thing Spring calls when a request hits a protected endpoint without being authenticated.

**The three lambda args:**
- `req` → `HttpServletRequest` — the incoming request.
- `res` → `HttpServletResponse` — where we write the error body.
- `ex` → `AuthenticationException` — the specific exception that triggered this (we don't inspect it here; could log it for forensics).

**Why we use `errorWriter.write(...)` here:** our existing writer handles response status + content type + body serialization. Reusing it means one source of truth for "what a 401 looks like."

**Message chosen:** `"Authentication required"` — generic. Don't reveal why specifically (missing header? empty? no user?); let the attacker guess. Our filter branches have specific messages when they fire; the entry point is the "nothing was present at all" fallback.

### `.accessDeniedHandler((req, res, ex) -> ...)`

**What it is:** registers a custom `AccessDeniedHandler` — the thing Spring calls when a user **IS** authenticated but **doesn't** have the required authority.

**Same three lambda args** as above, except `ex` is an `AccessDeniedException` (different type, extends `RuntimeException`, not `AuthenticationException`).

**403, not 401:** 401 means "you need to authenticate." 403 means "you authenticated, but you can't do this." Different semantic.

**Message chosen:** `"You do not have permission to access this resource"` — tells the client what happened (not an auth bug on their side) without revealing WHICH authority they lack.

---

## The two lambdas don't short-circuit anything

Unlike our filter's branches which call `return;` to stop the filter chain, these lambdas just write the response. Spring Security's `ExceptionTranslationFilter` already stopped the chain — it's calling us to produce the response body.

**No `return;` needed** because the lambdas have `void` return anyway. Each one writes the response, then the method ends naturally.

---

## When each handler fires — summary matrix

| Request shape | What our filter does | What `AuthorizationFilter` does | Who writes the response |
|---|---|---|---|
| No `Authorization` header, public endpoint | passes through (MT16a) | permitAll → allows | Controller → 200 |
| **No `Authorization` header, protected endpoint** | passes through (MT16a) | **authenticated → throws** | **`AuthenticationEntryPoint`** → 401 |
| Valid token on public endpoint | sets SecurityContext (MT16k) | permitAll → allows | Controller → 200 |
| Valid token on protected endpoint, has required role | sets SecurityContext | allows | Controller → 200 |
| **Valid token, authenticated, but wrong role for endpoint** | sets SecurityContext | **`hasRole()` fails → throws** | **`AccessDeniedHandler`** → 403 |
| Bad token (expired/malformed/tampered) | one of MT16b-j fires → 401 | *never reached* | our writer directly |

**Our filter + MT17 handlers together cover every security rejection path.** Clients always see the same JSON structure.

---

## Full updated `SecurityConfig.filterChain`

```java
@Bean
public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {

    JwtAuthenticationFilter jwtFilter =
        new JwtAuthenticationFilter(jwtService, userDetailsService, errorWriter);

    http
        .csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth
            .requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
            .requestMatchers("/api/v1/auth/**").permitAll()
            .requestMatchers("/actuator/health").permitAll()
            .anyRequest().authenticated()
        )
        .exceptionHandling(e -> e                                              // ← NEW
            .authenticationEntryPoint((req, res, ex) ->
                errorWriter.write(res, HttpStatus.UNAUTHORIZED,
                                  "Authentication required",
                                  req.getRequestURI()))
            .accessDeniedHandler((req, res, ex) ->
                errorWriter.write(res, HttpStatus.FORBIDDEN,
                                  "You do not have permission to access this resource",
                                  req.getRequestURI()))
        )
        .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

    return http.build();
}
```

---

## Interview Q&A

**Q: Walk me through what happens when a request hits a protected endpoint with no `Authorization` header.**
**A:** My JWT filter sees no header, passes through (MT16a). The request flows down the chain. Spring Security's `AuthorizationFilter` reads the configured `requestMatchers()` rules, sees the endpoint requires `authenticated()`, checks `SecurityContext` — empty — throws `AuthenticationException`. `ExceptionTranslationFilter` catches it, delegates to my custom `AuthenticationEntryPoint` lambda, which calls `errorWriter.write(res, UNAUTHORIZED, ...)` producing the same JSON shape as my filter's own 401s. Clients see consistent errors from any source.

**Q: Why do you need `AuthenticationEntryPoint` AND `AccessDeniedHandler` separately — they're both just "forbidden"?**
**A:** Different HTTP semantics. 401 = "you need to authenticate — present credentials." 403 = "you authenticated, but you can't do this specific thing — don't bother retrying with the same credentials." Different root causes, different client responses: 401 → prompt login; 403 → show "no access" page. Also enables observability: 401 spikes mean auth is broken; 403 spikes mean roles are wrong. Separating them keeps the signal clean.

**Q: Why reuse `SecurityErrorResponseWriter` instead of writing the response inline in the lambdas?**
**A:** DRY. The writer handles status code, content-type, charset, and `ErrorResponse` serialization. Inlining would duplicate those four responsibilities in three places (filter, entry point, access-denied handler) — any format change requires three edits. One writer, one place.

---

## Gotchas
- **Mixing up the two:** entry point is for unauthenticated requests (401); access-denied is for authenticated-but-not-authorized (403). Swap them and your error messages lie.
- **Message leakage:** avoid detailed messages like "You need role ADMIN to access this." Just "insufficient permissions" — don't tell attackers your role names.
- **Not reaching the entry point:** if your JWT filter accidentally sets SecurityContext even on failures (e.g., forgot a `return`), the entry point never fires because downstream filters see "authenticated." Classic silent bug.
- **Forgetting `exceptionHandling` block:** Spring falls back to defaults — empty body, generic status. Works but looks unprofessional.

---

## Test commands

### Test 1 — No token on protected endpoint → clean 401
```bash
curl -i http://localhost:8081/api/v1/users/1
```
Expected before MT17: empty body or Spring's default HTML.
Expected after MT17:
```json
{
    "timestamp": "...",
    "status": 401,
    "error": "Unauthorized",
    "message": "Authentication required",
    "path": "/api/v1/users/1",
    "fieldErrors": null
}
```

### Test 2 — Valid token but 403 (will test fully in MT18 with role-based endpoint)
Will need an admin-only endpoint to properly test; coming in MT18.

### Test 3 — Regression — existing paths still work
```bash
curl -i http://localhost:8081/actuator/health
# → 200 (public)

curl -i -X POST http://localhost:8081/api/v1/users -H "Content-Type: application/json" \
  -d '{"email":"foo@x.com","password":"test1234password","firstName":"F","lastName":"L"}'
# → 201 (public)

curl -i http://localhost:8081/api/v1/users/1 -H "Authorization: Bearer bad.token.here"
# → 401 "Invalid Token" (our MT16e)
```

Our filter's branches still handle their cases; the entry point only fires when none of our filter branches do.
