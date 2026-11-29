# Identity-v2 MT11 — Minimal SecurityConfig

> **Covers:** identity-v2 MT11 (`SecurityFilterChain` bean — modern Spring Security 6 config; disables browser-oriented defaults; stateless; permits public endpoints).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/security/SecurityConfig.java` (original has full JWT wiring; MT11 version is stripped minimal).
> **Follow-up:** MT12 (CustomUserDetails + CustomUserDetailsService — auto-removes default "generated security password").

---

## Why this MT exists

- MT9 added `spring-boot-starter-security` → auto-config blocks ALL endpoints (401)
- MT10 built register endpoint → couldn't test (blocked)
- **MT11 unblocks** — permit `/register`, disable browser defaults, stateless sessions
- MT14-17 later add JWT filter + proper auth

**Layered build principle:** each MT = one clean layer. MT11 = foundation.

---

## Spring Security concepts — essential for MT11

### `@EnableWebSecurity`

Activates Spring Security web infrastructure. Auto-config enables by default; explicit annotation = best practice (documents intent).

### `SecurityFilterChain` bean (modern pattern)

```java
@Bean
public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    // configure http
    return http.build();
}
```

### Why bean-style over legacy `WebSecurityConfigurerAdapter`

**Pre-Spring Security 5.7 (DEPRECATED):**
```java
public class SecurityConfig extends WebSecurityConfigurerAdapter {
    @Override
    protected void configure(HttpSecurity http) throws Exception { ... }
}
```

**Modern (Spring Security 5.7+ / Spring Boot 3+):**
```java
public class SecurityConfig {
    @Bean public SecurityFilterChain filterChain(HttpSecurity http) throws Exception { ... }
}
```

Reasons:
- **Composable** — multiple `SecurityFilterChain` beans for different URL patterns (e.g., API vs admin)
- **Explicit bean pattern** — better DI testability
- **No inheritance** — favor composition (modern Java design)

**Interview filter:** seeing `extends WebSecurityConfigurerAdapter` in Spring Security 6 code = legacy / removed in Spring Security 7.

### `HttpSecurity` builder — fluent configuration

```java
http
    .csrf(...)
    .formLogin(...)
    .sessionManagement(...)
    .authorizeHttpRequests(...)
```

Each method = lambda (Java 8+ Customizer). Chains return `HttpSecurity` for fluent calls.

---

## Why disable 4 defaults

### 1. CSRF (`AbstractHttpConfigurer::disable`)

**What CSRF is:** Cross-Site Request Forgery — attacker tricks browser (with user's session cookie) into submitting form to legitimate site. Protection: anti-forgery token in each state-changing request.

**Why enabled by default:** designed for session-based browser apps. Server generates CSRF token, includes in HTML forms, validates on POST/PUT/DELETE.

**Why disable for REST APIs:**
- REST APIs **stateless** — no session cookie to steal
- Clients send `Authorization: Bearer <token>` header — attackers can't force browser to send custom headers cross-origin
- CORS + preflight provides cross-origin protection
- CSRF enabled on REST API → **every POST/PUT/DELETE curl fails with 403**

**Interview framing:**
> *"CSRF default enabled in Spring Security is for session-based browser apps. REST APIs with JWT bearer tokens stateless — attackers can't force browser to send custom Authorization headers from another origin (CORS blocks). SameSite cookie defaults add another layer. Disabling CSRF for REST APIs standard; keeping enabled breaks all mutations with 403 unless you hand-craft CSRF tokens."*

### 2. Form Login (`disable`)

**What it is:** Spring Security's default `/login` HTML form (browser redirect flow).

**Why disable:** REST API returns JSON. Clients don't want HTML redirects.

**Future (MT13):** `POST /api/v1/auth/login` endpoint returns JWT in JSON.

### 3. HTTP Basic (`disable`)

**What it is:** `Authorization: Basic base64(user:password)` — credentials every request.

**Why disable:**
- Base64 is encoding (reversible), NOT encryption — credentials visible in any middleman
- Credentials sent every request (vs JWT: once at login, then stateless token)
- No logout concept
- Server logs often capture full headers → credentials in logs

**Future (MT13-14):** JWT tokens via `Authorization: Bearer <token>` — stateless, revocable.

**Interview framing:**
> *"HTTP Basic sends base64(user:password) every request — base64 is encoding (reversible), not encryption. Even over HTTPS, server logs capture headers → credentials in logs. JWT bearer tokens: sent once at login, server validates signature stateless-ly, expire/revoke via refresh token flow. Industry standard: disable Basic for prod REST APIs, use JWT or OAuth2."*

### 4. Sessions STATELESS

**What it means:** Server doesn't track user sessions. Each request independent.

**Why for REST:**
- Microservices scale horizontally — stateful sessions require sticky load balancing or distributed session store
- JWT tokens self-contained → server doesn't remember who's logged in
- Simpler deployment (any instance handles any request)

**Opposite (STATEFUL):** server stores `HttpSession` → load balancer must route same user to same server (sticky) OR Redis/Hazelcast distributed store.

**Interview framing:**
> *"REST APIs with JWT are stateless by design — `sessionCreationPolicy(STATELESS)` tells Spring Security: never create session, never read session cookie, each request authenticated independently via header token. Enables horizontal scaling without sticky sessions. Alternative STATEFUL + Redis session store needed for traditional web apps with server-rendered pages. Microservices pattern: stateless always."*

---

## URL authorization DSL

```java
.authorizeHttpRequests(auth -> auth
    .requestMatchers("/api/v1/users/register", "/actuator/health").permitAll()
    .anyRequest().authenticated()
)
```

### Pattern evaluation order

**Spring Security evaluates in DECLARATION ORDER, picks FIRST match.** Rule: **specific first, generic last.**

- `permitAll` rules (narrow matches) → MUST come first
- `anyRequest().authenticated()` (catch-all) → MUST be LAST

Reversing order:
```java
.anyRequest().authenticated()                            // catches everything
.requestMatchers("/api/v1/users/register").permitAll()   // unreachable — never evaluated
```
Register endpoint would require auth → 401 → broken.

### Authorization vocab

| Keyword | Meaning |
|---|---|
| `permitAll()` | No auth check |
| `authenticated()` | Must have auth context (will have via JWT filter MT14+) |
| `hasRole('ADMIN')` | Must have ADMIN role (MT18) |
| `denyAll()` | Always reject (rare) |
| `anonymous()` | Only unauthenticated requests |

### `requestMatchers(HttpMethod, pattern)` vs `requestMatchers(pattern)`

```java
.requestMatchers(HttpMethod.POST, "/api/v1/users/register").permitAll()  // only POST
.requestMatchers("/api/v1/users/register").permitAll()                    // ALL methods
```

**Our choice (identity-v2):** path-only — only POST register exists currently, so no risk. For safety: add `HttpMethod.POST` specificity to prevent future GET/PUT/DELETE on same URL leaking.

### Why `/actuator/health` permitAll

Kubernetes liveness/readiness probes hit `/actuator/health` — if auth required, probes fail → pods restarted repeatedly. Make health public.

### Future permitAll additions

MT13 adds `/api/v1/auth/**` (login endpoint) to permitAll.
MT14+ JWT filter handles `anyRequest().authenticated()` by checking JWT in header.

---

## Location URL fix (carry-forward from MT10)

### Before (MT10 broken)
```java
URI location = ServletUriComponentsBuilder
    .fromCurrentRequest()              // /api/v1/users/register
    .path("/{id}")                     // → /api/v1/users/register/{id} ❌
```

Produced: `Location: /api/v1/users/register/42` (garbage)

### After (MT11 fix)
```java
URI location = ServletUriComponentsBuilder
    .fromCurrentContextPath()           // /
    .path("/api/v1/users/{id}")         // → /api/v1/users/{id}
```

Produces: `Location: /api/v1/users/42` ✅

### Interview framing
> *"`fromCurrentRequest()` returns FULL current request URI; `.path(...)` APPENDS. For endpoints with verb suffix like `/register`, appending a resource path produces concatenated junk (`/register/{id}`). `fromCurrentContextPath()` returns base URL only — safer starting point when building unrelated resource URLs. Lesson: method semantic matters — 'from' means base, not append; 'append' means to existing path."*

---

## Final file content

### `security/SecurityConfig.java`
```java
package com.commerce.identity.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@EnableWebSecurity
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
            .httpBasic(AbstractHttpConfigurer::disable)
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .formLogin(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/users/register", "/actuator/health").permitAll()
                .anyRequest().authenticated()
            )
            .build();
    }
}
```

---

## Verification results

### Test matrix (all passed)

| Test | Request | Expected | Actual |
|---|---|---|---|
| Register happy | POST + valid body | 201 + clean Location | ✅ `201`, `Location: /api/v1/users/5` |
| Duplicate | POST + existing email | 409 Conflict | ✅ |
| Validation fail | POST + empty body | 400 + fieldErrors | ✅ |
| Protected (unauth) | GET /api/v1/users/42 | 401/403 | ✅ `403` |
| Password leak | POST + distinctive password + log.debug + grep | ZERO matches | ✅ (user-verified) |

---

## What's NOT yet in MT11 (deliberate — later MTs)

- **`CustomUserDetailsService`** — MT12 (eliminates "generated security password" default log)
- **`AuthenticationManager` bean** — MT13 (for login endpoint)
- **JWT filter** — MT14-15 (`anyRequest().authenticated()` currently rejects all non-permit requests; JWT will satisfy)
- **CustomAuthenticationEntryPoint / AccessDeniedHandler** — MT17 (clean 401/403 JSON instead of default Spring responses)
- **`@EnableMethodSecurity`** — MT18 (for `@PreAuthorize("hasRole('ADMIN')")`)
- **CORS config** — later MT (when frontend origin needs whitelisting)

---

## Common pitfalls (interview + personal)

### Pitfall 1: `anyRequest().authenticated()` BEFORE specific permitAll rules
Specific rules unreachable → register endpoint requires auth → 401.

### Pitfall 2: Forget `csrf.disable()`
Every POST returns 403 "Invalid CSRF Token" — silent breakage for REST clients.

### Pitfall 3: Legacy `WebSecurityConfigurerAdapter` pattern
Deprecated in Spring Security 5.7, removed in Spring Security 7. Use `SecurityFilterChain` bean.

### Pitfall 4: Not setting `STATELESS`
Default creates HttpSession per request → scaling issues, memory bloat, sticky-session requirement.

### Pitfall 5: Keep httpBasic enabled
Even if not using it, `Authorization: Basic ...` header still processed → footgun potential. Explicit disable.

### Pitfall 6: `permitAll("/api/v1/users/**")` catch-all when you want only register
Future MT18 endpoints (`/me`, `/approve`) accidentally public → security hole.

### Pitfall 7: `fromCurrentRequest() + .path("/{id}")` when URL has verb suffix
Produces concatenated junk (`/register/{id}`). Use `fromCurrentContextPath() + explicit path`.

### Pitfall 8: "Generated security password" log persists
Comes from `UserDetailsServiceAutoConfiguration` creating default `user` bean when no `UserDetailsService` defined. Fix = define `UserDetailsService` (MT12) OR exclude autoconfig. Not security bug, log noise.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT11 (minimal SecurityConfig)
- Files built: `src/main/java/com/commerce/identity/security/SecurityConfig.java` (new)
- Files modified: `src/main/java/com/commerce/identity/user/UserController.java` (Location URL fix)
- Related MASTER_PLAN entry: Phase 2, MT11 ✅
- Reference: original identity `security/SecurityConfig.java`
