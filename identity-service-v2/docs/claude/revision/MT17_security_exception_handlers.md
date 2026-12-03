# MT17 — CustomAuthenticationEntryPoint + CustomAccessDeniedHandler (Hinglish)

> **Status:** ✅ Complete (2026-12-03)
> **Order note:** Done AFTER MT18 (plan flipped) — endpoints pehle banaye taki broken default behavior (403 empty body) dikh jaye, phir MT17 se fix kiya.

## Scope

Spring Security ke filter-chain authorization failures ko proper JSON responses mein convert karna. 2 new files + SecurityConfig wire-up.

## Files

- `security/CustomAuthenticationEntryPoint.java` — implements `AuthenticationEntryPoint` → 401 "Authentication Required"
- `security/CustomAccessDeniedHandler.java` — implements `AccessDeniedHandler` → 403 "Access Denied"
- `security/SecurityConfig.java` — added `.exceptionHandling(...)` DSL block wiring both

## Problem solved

MT16 filter JWT-specific failures handle karta hai (11 branches). Lekin **2 paths filter ko bypass karke Spring's internal authorization layer tak pahunchte**:

1. **No token on protected URL** — MT16a pass-through → AnonymousAuthFilter sets anonymous → AuthorizationFilter rejects
2. **Authenticated user wrong role** — `@PreAuthorize` fails → AccessDeniedException thrown

Dono cases mein Spring default: **403 empty body** (confusingly wrong — should be 401 vs 403 distinction, and both should have JSON).

## Two interfaces

### `AuthenticationEntryPoint` → 401
Fires: **anonymous** principal on protected URL (user ne pehchan nahi batayi).
Method name `commence()` — Spring convention: "authentication ab commence (shuru) karni chahiye."
HTTP semantic: **"I don't know who you are — login first."**

### `AccessDeniedHandler` → 403
Fires: user **authenticated** hai lekin role/permission nahi.
Method name `handle()`.
HTTP semantic: **"I know you, but you can't do this."**

## The 401 vs 403 distinction

| Status | Meaning | Example |
|---|---|---|
| **401 Unauthorized** | "Who are you?" | No token, expired token |
| **403 Forbidden** | "I know you, but denied" | ROLE_USER trying admin endpoint |

Spring default returns **403 for both** — semantically wrong. Custom handlers fix this.

## Flow after MT17

### Scenario 1: No token on `/me`
```
Request → JwtAuthFilter (MT16a: pass-through, no header)
       → AnonymousAuthFilter (anonymous principal set)
       → AuthorizationFilter (anonymous fails authenticated() → AccessDeniedException)
       ← ExceptionTranslationFilter catches
       → "was authenticated? NO" → calls AuthenticationEntryPoint.commence()
       → CustomAuthenticationEntryPoint writes 401 JSON "Authentication Required"
```

### Scenario 2: ROLE_USER hits admin endpoint
```
Request → JwtAuthFilter (MT16a-k all pass, SecurityContext populated)
       → AuthorizationFilter / @PreAuthorize (hasRole('ADMIN') → false → AccessDeniedException)
       ← ExceptionTranslationFilter catches
       → "was authenticated? YES" → calls AccessDeniedHandler.handle()
       → CustomAccessDeniedHandler writes 403 JSON "Access Denied"
```

### Scenario 3: Expired token
```
Request → JwtAuthFilter (MT16d catches ExpiredJwtException, writes 401 directly)
       → chain terminates; MT17 NEVER reached
```

**MT16 and MT17 are complementary**, not duplicative.

## Code (final)

### CustomAuthenticationEntryPoint
```java
@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        errorResponseWriter.write(
                response, HttpStatus.UNAUTHORIZED,
                "Authentication Required", request.getRequestURI()
        );
    }
}
```

### CustomAccessDeniedHandler
```java
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException, ServletException {
        errorResponseWriter.write(
                response, HttpStatus.FORBIDDEN,
                "Forbidden , Access Denied", request.getRequestURI()
        );
    }
}
```

### SecurityConfig wiring
```java
.exceptionHandling(e -> e
        .accessDeniedHandler(accessDeniedHandler)
        .authenticationEntryPoint(authenticationEntryPoint))
```

## Key decisions

### 1. `@Component` on both handlers (unlike JwtAuthenticationFilter)
JwtAuthenticationFilter mein `@Component` NAHI tha — double-registration problem (Spring Boot auto-register + manual `addFilterBefore`). MT17 handlers mein `@Component` SAFE hai — wiring explicit hai (`.exceptionHandling(...)`), auto-registration nahi.

### 2. Reuse `SecurityErrorResponseWriter` (MT15)
Dono handlers same writer use karte. **4-layer error consistency** — GlobalExceptionHandler + MT16 filter + MT17 EntryPoint + MT17 AccessDeniedHandler — sab same `ErrorResponse` JSON shape produce karte.

### 3. Generic messages ("Authentication Required", "Access Denied")
- Technology-agnostic: "Token Missing" JWT-specific — hum future mein OAuth2/cookies add karen to message fit nahi hoga
- Minimal info leak: attacker ko yahi batana ki "login karo" — scheme reveal nahi karna
- Interface contract: `AuthenticationEntryPoint` Spring ka generic abstraction hai, not JWT-specific

### 4. MT16a stays pass-through (separation of concerns)
MT16a no-header pe `return 401 "Token Missing"` NAHI kar sakta — filter **URL-agnostic** hai. `/register` (permitAll) ke liye bhi pass-through hona chahiye. URL rules SecurityConfig mein hain; filter unhe check nahi karega. AuthorizationFilter decides → MT17 handler produces final response.

## Bugs caught in review

1. **Silent config hole** — User pehli bar fields inject kiye but `.exceptionHandling(...)` block missing. Spring beans inject ho rahe the lekin consume kahin nahi. Compile OK, startup OK, runtime 403 empty body. Classic "field injected but never wired" misconfiguration. Added `.exceptionHandling(e -> e.accessDeniedHandler(...).authenticationEntryPoint(...))`.

2. **`@PreAuthorize` AOP-bypass trap** — After MT17 handlers wired, tested with ROLE_USER hitting `/approve` endpoint. **Expected:** 403 JSON via CustomAccessDeniedHandler. **Got:** 500 stack trace mentioning `ThrowingMethodAuthorizationDeniedHandler` + `AuthorizationManagerBeforeMethodInterceptor` + `CglibAopProxy`. Root cause: Spring Security 6 has a **dual authorization architecture**:
   - **URL-level security** (`.hasRole()` in SecurityConfig) throws `AccessDeniedException` from `AuthorizationFilter` (in filter chain) → caught by `ExceptionTranslationFilter` → routes to `CustomAccessDeniedHandler` ✅
   - **Method-level security** (`@PreAuthorize`) throws `AuthorizationDeniedException` via AOP proxy AFTER filter chain — bubbles past DispatcherServlet — `ExceptionTranslationFilter` is UPSTREAM in filter chain, already passed → **bypasses CustomAccessDeniedHandler** ❌

   **Fix:** Added `@ExceptionHandler(AccessDeniedException.class)` method to `GlobalExceptionHandler` (parent class catches `AuthorizationDeniedException` subclass). `@RestControllerAdvice` lives in DispatcherServlet's error-resolution chain — catches AOP-thrown exceptions.

3. **`java.nio.file.AccessDeniedException` import trap** — Added the handler but still got 500s. IDE auto-imported wrong class: `java.nio.file.AccessDeniedException` (filesystem errors) instead of `org.springframework.security.access.AccessDeniedException` (authorization). Same name, totally unrelated classes. `@ExceptionHandler` matches by exact class → no match → fell through to generic `Exception.class` handler. **Fix:** corrected import to `org.springframework.security.access.AccessDeniedException`.

## The dual-authz architecture (critical interview topic)

```
Request arrives
  ↓
┌─ Servlet Filter Chain ─────────────────────────────────┐
│  JwtAuthenticationFilter (MT16)                         │
│  AuthorizationFilter  ← URL .hasRole() HERE             │
│    throws AccessDeniedException                         │
│  ExceptionTranslationFilter                             │
│    catches → CustomAccessDeniedHandler ✅               │
└────────────────────────────────────────────────────────┘
  ↓ (if authorized)
┌─ DispatcherServlet + AOP ──────────────────────────────┐
│  Controller AOP Proxy (Cglib)                           │
│  @PreAuthorize check  ← Method-level HERE               │
│    throws AuthorizationDeniedException                  │
│  Bubbles up past DispatcherServlet                      │
│    → @RestControllerAdvice.handleAccessDenied ✅        │
└────────────────────────────────────────────────────────┘
```

**Two completely separate code paths. One handler per path.** `AuthorizationDeniedException extends AccessDeniedException` — so catching the parent catches both at `@RestControllerAdvice`.

## "Who handles what" table

| Trigger | Thrown by | Caught by | Response |
|---|---|---|---|
| No token on protected URL | `AuthorizationFilter` (anonymous fails) | `CustomAuthenticationEntryPoint` | 401 "Authentication Required" |
| URL-level `.hasRole()` denial | `AuthorizationFilter` | `CustomAccessDeniedHandler` | 403 "Forbidden , Access Denied" |
| `@PreAuthorize` denial | AOP proxy | `GlobalExceptionHandler.handleAccessDenied` | 403 "Access denied" |
| JWT-specific failures | MT16 filter branches | writes directly via SecurityErrorResponseWriter | 401 (specific messages) |
| Business exceptions (404, 409, 400) | Service/controller | GlobalExceptionHandler specific methods | 404/409/400 JSON |

**5 layers, same ErrorResponse JSON shape.**

## Is CustomAccessDeniedHandler "dead code" right now?

**Technically yes** — SecurityConfig currently uses only `.permitAll()` + `.authenticated()`, no URL-level `.hasRole()`. But keep it:
- Phase 7 integration will add URL rules (e.g., `.requestMatchers("/admin/**").hasRole("ADMIN")`)
- Defense-in-depth — proper JSON out of the box when URL rules added
- Architectural clarity — code reader sees "this project handles both authz paths"

## Testing

| Test | Expected |
|---|---|
| `GET /me` without token | 401 JSON "Authentication Required" |
| `PATCH /users/{id}/approve` as ROLE_USER | 403 JSON "Access Denied" |
| `GET /me` with valid token | 200 + UserResponse (regression) |
| `PATCH /users/{id}/approve` as ROLE_ADMIN | 200 + UserResponse (regression) |
| `GET /me` with expired token | 401 "Token Expired" (MT16d catches first, NOT MT17 — proves filter-first chain) |

## The 4-layer error consistency (interview framing)

Ab 4 error layers same JSON shape produce karte:

| Layer | Triggered by | Writer | Example |
|---|---|---|---|
| GlobalExceptionHandler (MT5) | Business exceptions (controller/service) | ResponseEntity | 404, 409, 400 validation |
| JwtAuthenticationFilter (MT16) | JWT-specific failures | SecurityErrorResponseWriter | 401 "Token Expired", "Invalid Token" |
| CustomAuthenticationEntryPoint (MT17) | Anonymous on protected URL | SecurityErrorResponseWriter | 401 "Authentication Required" |
| CustomAccessDeniedHandler (MT17) | Role check fail | SecurityErrorResponseWriter | 403 "Access Denied" |

Frontend ek hi JSON parsing logic chala sakta hai — all failure modes.

## Interview framing

> *"MT17 Spring Security ke 2 filter-chain authorization failure modes handle karta hai jo MT16 JWT filter se bypass hote. `AuthenticationEntryPoint.commence()` anonymous principal ke liye fire hota via `ExceptionTranslationFilter` — maps to 401. `AccessDeniedHandler.handle()` authenticated-but-forbidden pe fire hota — maps to 403. Default Spring 403 for both — semantically wrong. Dono handlers `SecurityErrorResponseWriter` (MT16 se reuse) ko delegate karte — 4 error layers same ErrorResponse JSON shape produce karte. This is the final piece for error-surface consistency. Classic trap during impl: fields inject kar diye but `.exceptionHandling(...)` DSL block wire karna bhool gaya — Spring compile OK, startup OK, runtime default 403 empty body — silent misconfiguration. Analogous to @EnableMethodSecurity trap in MT18."*

## Next

**MT23** — First Operability MT: CorrelationIdFilter + MDC + JSON logback. Kyun: production-grade observability shuru. Request tracing across microservices ke liye correlation ID essential hai, especially Phase 7 integration ke time jab 2-3 services connect honge.
