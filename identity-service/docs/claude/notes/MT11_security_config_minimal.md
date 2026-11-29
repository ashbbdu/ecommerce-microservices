# MT11 — Minimal `SecurityConfig`

## One-line summary
Production-shaped `SecurityFilterChain` bean: stateless session, CSRF/HTTP Basic/formLogin disabled, specific `permitAll` matchers for public endpoints, `anyRequest().authenticated()` catchall.

---

## The `SecurityFilterChain` bean (SB 3+ way)

Pre-SB 3: extend `WebSecurityConfigurerAdapter`. **Deprecated and removed in SB 3.**

Modern:
```java
@Bean
public SecurityFilterChain filterChain(HttpSecurity http) throws Exception { ... }
```

Benefits:
- Composition over inheritance.
- Multiple chains possible (per-URL-group with `@Order`).
- Method name = bean name — keep descriptive.

---

## The DSL (fluent config)

```java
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
    );
return http.build();
```

**Order of matchers matters.** Spring evaluates top-down, first match wins. `anyRequest()` MUST be last.

---

## `SessionCreationPolicy.STATELESS` — critical for JWT

| Policy | Behavior |
|---|---|
| `IF_REQUIRED` (default) | Creates HttpSession when auth needs state |
| **`STATELESS`** | **Never creates HttpSession. Every request stands alone.** |

**For JWT APIs: STATELESS always.**

What it does:
- No `HttpSession` created, ever.
- `SecurityContext` not persisted between requests. Your filter must repopulate it from the JWT on every request.
- No `JSESSIONID` cookie. No session storage to scale. No session-fixation attacks.

Forgot it → you have a weird hybrid: JWT auth works, BUT a session cookie also gets set. "Stateless" service with state.

---

## Why CSRF disabled

CSRF attacks exploit **cookie-based auth** — browser auto-sends auth cookie on cross-site requests. Protection: a CSRF token the attacker can't guess.

**For JWT APIs:** no cookies, no auto-attached auth. CSRF is impossible. **Disabling is correct.**

Re-enable only if: cookie-based session auth OR a form-submitting web UI.

---

## Why HTTP Basic + formLogin disabled

Both default-enabled by Spring Security. Explicitly disable:
- **HTTP Basic** — base64 username:password in headers. Not what we want.
- **formLogin** — renders a login HTML page and redirects. REST APIs don't have HTML.

Also prevents Spring from auto-redirecting 401 to `/login` (which doesn't exist in our API).

---

## `requestMatchers` with HTTP method

```java
.requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
```

**Specific HTTP method matters.** Without it, `permitAll` applies to GET/PUT/DELETE too — opens up every operation on that path.

```java
.requestMatchers("/api/v1/users/**").permitAll()  // ← too broad; opens everything
```

**Rule: always specify the HTTP method when permitting.**

---

## Default-deny — the `anyRequest().authenticated()` catchall

Must be last. Catches any URL not explicitly permitted → requires auth.

**Right security posture:** default-deny.
- New endpoint added → automatically protected.
- Forgot to list an endpoint → fails safe (401), not accidentally public.

---

## Planned path layout

| Path | Method | Access |
|---|---|---|
| `POST /api/v1/users` | POST | permitAll (self-registration) |
| `/api/v1/users/**` | GET/PUT/DELETE | authenticated |
| `/api/v1/auth/**` | * | permitAll (login, future refresh) |
| `/actuator/health` | GET | permitAll (LB probes) |
| `/actuator/**` | * | authenticated (tighten in MT24) |

---

## Interview Q&A

**Q: Why `SessionCreationPolicy.STATELESS`?**
**A:** JWT APIs don't need server sessions — each request carries its credentials. STATELESS ensures (1) no HttpSession created, (2) no JSESSIONID cookie, (3) `SecurityContext` not persisted between requests — our filter repopulates it from the Authorization header per request. Prevents the weird hybrid where JWT auth works but a session cookie also gets set.

**Q: Why disable CSRF for a REST API?**
**A:** CSRF attacks require cookie-based auth (browser auto-attaches). JWT uses an Authorization header — browsers don't auto-attach that cross-site. CSRF is impossible for a JWT API. If I ever add cookie-based sessions or a form-submitting UI, I'd re-enable it.

**Q: Why default-deny with `anyRequest().authenticated()` instead of permitting known paths and defaulting to open?**
**A:** Fail-safe posture. If I add a new endpoint and forget to list it in SecurityConfig, it stays protected (401) instead of accidentally becoming public. Default-open is the single most common cause of inadvertent security leaks in REST APIs.

---

## Gotchas
- `anyRequest()` NOT last → everything matches it first → specific permit rules never fire.
- `/api/v1/users/**` permitAll → public DELETE on any user. Always HTTP-method-specific.
- Forgetting `@EnableWebSecurity` — technically auto-configured in SB 3 but adding it signals intent.
- Spring Boot's actuator auto-config has its own security — `/actuator/health` requires explicit permit for LB probes.
