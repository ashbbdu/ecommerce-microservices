# Lesson 6 — `SecurityConfig`: Filter Chain, Permits, Stateless Session

**Context:** JWT banane (L4) + public key expose (L5) ka code hai. Ab **security policy layer** — konse endpoint public, konse protected, konsa filter kab chalega — SecurityConfig decide karti hai.

**Depends on:** Lessons 1-5.

---

## 6.1 Problem

Spring Security by default sab endpoints lock karti hai + HTTP Basic prompt. Hamein:

1. Login/register public.
2. JWKS public.
3. `/actuator/health` public.
4. Baaki authenticated.
5. No HTTP Basic / form login.
6. Stateless (JWT).
7. JWT filter wire.
8. Custom 401/403 JSON.

---

## 6.2 Full code

```java
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
@EnableMethodSecurity
public class SecurityConfig {
    private final UserDetailsService userDetailsService;
    private final JwtService jwtService;
    private final SecurityErrorResponseWriter errorWriter;
    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;
    private final CustomAccessDeniedHandler customAccessDeniedHandler;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(
                jwtService, userDetailsService, errorWriter
        );

        http.formLogin(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth ->
                        auth
                                .requestMatchers(HttpMethod.POST, "/api/v1/users/register").permitAll()
                                .requestMatchers("/api/v1/auth/**").permitAll()
                                .requestMatchers("/actuator/health").permitAll()
                                .requestMatchers("/.well-known/jwks.json").permitAll()
                                .anyRequest().authenticated())
                .exceptionHandling(e ->
                        e.authenticationEntryPoint(customAuthenticationEntryPoint)
                                .accessDeniedHandler(customAccessDeniedHandler))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }
}
```

---

## 6.3 Class annotations (4)

| Annotation | Role |
|---|---|
| `@Configuration` | Spring config class, has `@Bean` methods |
| `@EnableWebSecurity` | **Main switch**. Without it, custom SecurityFilterChain doesn't wire. |
| `@RequiredArgsConstructor` | Lombok constructor for `final` fields |
| `@EnableMethodSecurity` | Enables `@PreAuthorize` on controller methods |

---

## 6.4 Dependencies (5)

- `UserDetailsService` — DB user loader.
- `JwtService` — sign/verify JWT.
- `SecurityErrorResponseWriter` — writes `ErrorResponse` JSON.
- `CustomAuthenticationEntryPoint` — 401 handler.
- `CustomAccessDeniedHandler` — 403 handler.

---

## 6.5 `filterChain` bean

`SecurityFilterChain` = output of Spring Security's configuration. Fluent builder via `HttpSecurity` → `.build()` → embedded into Tomcat's servlet filter chain. Every HTTP request passes through this before hitting the controller.

---

## 6.6 `JwtAuthenticationFilter` — NOT `@Component`

```java
JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(
        jwtService, userDetailsService, errorWriter
);
```

**Why NOT `@Component`:**
- Spring Boot auto-registers `@Component` filters AS servlet filters.
- Plus Spring Security adds it via `.addFilterBefore`.
- **Double registration → filter runs 2x per request.**

**Solution:** plain class, manually instantiate in SecurityConfig.

### Interview framing

> *"If `JwtAuthenticationFilter` is `@Component`, Spring Boot's filter auto-registration AND Spring Security's `addFilterBefore` both wire it → filter runs twice per request. The pattern is to keep it a plain class and instantiate it only inside SecurityConfig."*

---

## 6.7 The 3 disables

```java
.formLogin(AbstractHttpConfigurer::disable)
.csrf(AbstractHttpConfigurer::disable)
.httpBasic(AbstractHttpConfigurer::disable)
```

- **`formLogin.disable`** — no HTML form at `/login`.
- **`csrf.disable`** — CSRF relevant only for cookie auth; JWT is header-based so impossible. Leaving CSRF on would 403 every POST/PUT/DELETE.
- **`httpBasic.disable`** — no default Basic prompt + random password.

Method reference syntax: `AbstractHttpConfigurer::disable` = `cfg -> cfg.disable()`.

---

## 6.8 Stateless session

```java
.sessionManagement(session ->
        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
```

**Policies:**
- `ALWAYS` — always create session.
- `IF_REQUIRED` — create if needed (default).
- `NEVER` — don't create, use if exists.
- `STATELESS` — never create, never use.

**For JWT microservices: always STATELESS.** No JSESSIONID, no cross-request auth persistence. Each request authenticated independently.

### Interview framing

> *"STATELESS mandatory for JWT. Spring Security won't create JSESSIONID or persist auth server-side. JWT carries state in the Authorization header per request. Simplifies horizontal scaling — no sticky sessions, no shared session store."*

---

## 6.9 `authorizeHttpRequests` — URL rules

Rules evaluated **in order**. First match wins. `.anyRequest()` must be LAST.

```java
.requestMatchers(HttpMethod.POST, "/api/v1/users/register").permitAll()   // only POST, not GET
.requestMatchers("/api/v1/auth/**").permitAll()                           // deep wildcard
.requestMatchers("/actuator/health").permitAll()                          // precise, not /actuator/**
.requestMatchers("/.well-known/jwks.json").permitAll()
.anyRequest().authenticated()                                              // catch-all
```

**Actions:** `.permitAll()`, `.authenticated()`, `.hasRole("ADMIN")`, `.hasAnyRole("ADMIN", "USER")`, `.denyAll()`.

**Pattern syntax:**
- `/api/v1/auth/login` — exact.
- `/api/v1/auth/**` — deep wildcard (any depth).
- `/api/v1/auth/*` — one segment only.

**Important: `/actuator/health` precise match.** Not `/actuator/**` — other actuator endpoints (`/info`, `/metrics`, `/env`) leak internals.

---

## 6.10 Exception handling — custom 401/403

```java
.exceptionHandling(e ->
        e.authenticationEntryPoint(customAuthenticationEntryPoint)
                .accessDeniedHandler(customAccessDeniedHandler))
```

**Why custom:** Spring Security's defaults = redirect to login form OR Basic auth challenge. Wrong for JSON API.

**Two handlers:**
- `authenticationEntryPoint` → 401 (not authenticated).
- `accessDeniedHandler` → 403 (authenticated but role insufficient).

Both write standardized `ErrorResponse` JSON via `SecurityErrorResponseWriter`.

### Interview framing

> *"Spring Security's default 401 is redirect to login form or HTTP Basic challenge — wrong for JSON APIs. Custom `AuthenticationEntryPoint` + `AccessDeniedHandler` write standard `ErrorResponse` JSON. Clients get consistent error envelopes regardless of which layer rejected the request."*

---

## 6.11 Filter position — `addFilterBefore`

```java
.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
```

Spring Security has ~15 built-in filters. Our JWT filter must run **before `UsernamePasswordAuthenticationFilter`** (default form-auth filter). Otherwise form-auth tries first → wrong order.

**Options:**
- `.addFilterBefore(filter, OtherFilter.class)` — insert before.
- `.addFilterAfter(filter, OtherFilter.class)` — insert after.
- `.addFilterAt(filter, OtherFilter.class)` — replace at same position.

---

## 6.12 `AuthenticationManager` bean

```java
@Bean
public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
    return configuration.getAuthenticationManager();
}
```

**Why expose:**
- Spring Security 6+ doesn't auto-register `AuthenticationManager`.
- `AuthServiceImpl.login()` uses it to validate credentials.
- Without this bean → `NoSuchBeanDefinitionException` on injection.

Boilerplate pattern — copy as-is.

---

## 6.13 Full chain flow (request lifecycle)

```
HTTP request
  ↓
Tomcat
  ↓
Spring Security filter chain:
  1. SecurityContextHolderFilter
  2. CsrfFilter (no-op, disabled)
  3. JwtAuthenticationFilter  ← our filter
     - extract JWT from header
     - verify signature
     - populate SecurityContext
     - pass down chain
  ...
  N. UsernamePasswordAuthenticationFilter (sees SecurityContext populated, skips)
  ...
  Last. AuthorizationFilter
     - checks .authorizeHttpRequests rules
     - triggers EntryPoint / AccessDeniedHandler on reject
  ↓
Controller
  - @PreAuthorize runs
  - business logic
  ↓
Response
```

---

## 6.14 Common pitfalls

1. **`@EnableMethodSecurity` missing** → `@PreAuthorize` silently ignored.
2. **`@EnableWebSecurity` missing** → `SecurityFilterChain` not wired into Tomcat.
3. **`JwtAuthenticationFilter` as `@Component`** → runs 2x per request.
4. **Session policy not `STATELESS`** → JSESSIONID cookies, breaks JWT model.
5. **`.anyRequest()` not last** → rules after it never evaluated.
6. **Forgot CSRF disable** → all POST/PUT/DELETE get 403.
7. **`/actuator/**` instead of `/actuator/health`** → leaks `/metrics`, `/env`.
8. **`addFilterAfter` wrong direction** → wrong chain order.
9. **Form login left on** → HTML 401 pages, broken JSON clients.
10. **`AuthenticationManager` not exposed** (Spring Security 6+) → `AuthService` can't inject.

---

## 6.15 Interview Q&A

**Q: Why NOT `@Component` on `JwtAuthenticationFilter`?**
> *"Double registration. Spring Boot auto-registers `@Component` filters AS servlet filters, and Spring Security's `addFilterBefore` also registers. Filter runs twice per request — DB hits doubled, SecurityContext population repeated. Fix: plain class, manual `new` in SecurityConfig, Spring Security owns lifecycle exclusively."*

**Q: Why `STATELESS` session?**
> *"JWT carries session state in the Authorization header on every request. Spring Security creating JSESSIONID cookies would duplicate state and tie clients to specific instances. STATELESS = never create, never use. Horizontal scaling simplified: no sticky sessions, no shared store."*

**Q: Why disable CSRF?**
> *"CSRF only relevant for cookie auth, where browsers auto-send cookies on cross-site requests. JWT in Authorization header isn't auto-attached — CSRF impossible. Leaving CSRF filter on blocks every POST/PUT/DELETE with 403 for missing CSRF token. Pure API bug, no security benefit."*

**Q: Why `addFilterBefore(..., UsernamePasswordAuthenticationFilter.class)`?**
> *"UsernamePasswordAuthenticationFilter is default form-auth filter. Our JWT filter must run BEFORE it — extract JWT, populate SecurityContext. When UsernamePasswordAuthenticationFilter runs later, SecurityContext is already populated, it skips. If we added JWT filter AFTER, the form-auth filter would try to redirect to a login form first."*

**Q: Why expose `AuthenticationManager` as bean?**
> *"Spring Security 6+ doesn't auto-register it. `AuthServiceImpl.login()` uses it to delegate credential validation. Without this `@Bean` declaration, injection fails with `NoSuchBeanDefinitionException`. Boilerplate pattern — extract from `AuthenticationConfiguration`."*

**Q: Why `/actuator/health` precise but not `/actuator/**`?**
> *"Health endpoint needs no auth (load balancer, K8s probe). Other actuator endpoints — `/info`, `/metrics`, `/env`, `/beans` — leak internal state and must require auth. Precise matching prevents information disclosure."*

---

## 6.16 Yaad rakhne wali 10 lines

1. **`@EnableWebSecurity`** = main switch. Without it, chain not wired.
2. **`@EnableMethodSecurity`** = `@PreAuthorize` support.
3. **`JwtAuthenticationFilter` NOT `@Component`** — prevents double registration.
4. **3 disables:** formLogin, CSRF, httpBasic.
5. **`STATELESS` session policy** mandatory for JWT.
6. **URL rules in order; `.anyRequest()` last.**
7. **Precise `/actuator/health`** — not `/actuator/**`.
8. **Custom 401/403 handlers** for JSON error envelopes.
9. **`.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`** — correct position.
10. **`AuthenticationManager` @Bean required** on Spring Security 6+.

---

## Next

**Lesson 7** — End-to-end login + verify flow — all pieces jodke pura picture. Login journey → JWT issued → next request → verified → authorized. Pichli 6 lessons ka integration view.
