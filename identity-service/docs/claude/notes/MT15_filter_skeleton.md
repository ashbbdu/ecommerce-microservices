# MT15 — `JwtAuthenticationFilter` skeleton + `SecurityErrorResponseWriter`

## One-line summary
Pass-through filter extending `OncePerRequestFilter`, inserted into Spring Security chain via `addFilterBefore` in `SecurityConfig`. **No `@Component`** on filter (avoids double-registration). Shared `@Component` writer for 401/403 JSON bodies.

---

## Three files, each with its purpose

| File | Purpose |
|---|---|
| `JwtAuthenticationFilter` | Intercepts every request. Pass-through in MT15; 11 branches land in MT16. |
| `SecurityErrorResponseWriter` | Writes consistent JSON error body for filter-level rejections. Used by filter (MT16b-j) AND MT17's entry point / access-denied handler. |
| `SecurityConfig` | Constructs the filter manually (not a bean), registers via `addFilterBefore`. |

---

## Where the filter sits in Spring Security's chain

```
Request
  ↓
SecurityContextPersistenceFilter     (no-op in stateless)
  ↓
LogoutFilter
  ↓
UsernamePasswordAuthenticationFilter  ← we insert BEFORE this
  ↓
JwtAuthenticationFilter               ← OUR FILTER (populates SecurityContext from JWT)
  ↓
...
  ↓
ExceptionTranslationFilter            (catches auth/access exceptions → entry point / handler)
  ↓
AuthorizationFilter                   (checks requestMatchers rules)
  ↓
DispatcherServlet → Controller
```

**Why `addFilterBefore(UsernamePasswordAuthenticationFilter.class)`:** by the time `AuthorizationFilter` runs, `SecurityContext` must already contain the authenticated user, or everything 401s. Our filter sets it from the JWT.

---

## `OncePerRequestFilter` vs raw `Filter`

Two reasons to extend `OncePerRequestFilter`:
1. **Run-once guarantee.** Servlet spec allows filters to re-run on FORWARD/INCLUDE/ASYNC dispatcher types. `OncePerRequestFilter` guarantees exactly one execution per HTTP request.
2. **Cleaner API.** Override `doFilterInternal(HttpServletRequest, HttpServletResponse, FilterChain)` — no manual `ServletRequest` casts.

---

## The CRITICAL "no `@Component`" rule — Path A vs Path B

### Path A (what we chose)

```java
// Filter: plain class
public class JwtAuthenticationFilter extends OncePerRequestFilter { ... }

// SecurityConfig: inject the deps, construct the filter manually
@RequiredArgsConstructor
public class SecurityConfig {
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorWriter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(
            jwtService, userDetailsService, errorWriter
        );
        http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        ...
    }
}
```

**Filter is NOT a bean.** Spring Boot's `Filter` auto-registration doesn't see it. Runs exactly once (only in Spring Security's chain).

### Path B

```java
// Filter: @Component
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorWriter;
}

// MUST also add this bean:
@Bean
public FilterRegistrationBean<JwtAuthenticationFilter> disable(JwtAuthenticationFilter filter) {
    FilterRegistrationBean<JwtAuthenticationFilter> reg = new FilterRegistrationBean<>(filter);
    reg.setEnabled(false);
    return reg;
}
```

Filter IS a bean. Spring Boot auto-registers it in the servlet chain. Must explicitly disable with `FilterRegistrationBean(setEnabled(false))` to prevent double registration.

---

## The double-registration trap

**Spring Boot auto-registers EVERY `Filter` bean into the servlet filter chain.** (The servlet chain is distinct from Spring Security's chain.)

So if filter is `@Component`:
1. Spring Boot auto-registers it in servlet chain → runs on every request.
2. SecurityConfig's `addFilterBefore` registers it in Spring Security chain → also runs.

**Filter runs TWICE.** Token parsed twice. Side effects fire twice. Debugging is painful.

**Fix:** either Path A (not a bean) or Path B (bean + disable).

---

## The DI mental model (what we tripped on in MT15)

**`@Component` makes a class INJECTABLE, not inject-capable.**

- Beans receive dependencies only when **they themselves** are beans (Spring creates them).
- Non-beans (like a Path-A filter) can't magically "see" other beans. **Something that IS a bean has to pass them in.**

That's why `SecurityConfig` injects the three deps (jwtService, userDetailsService, errorWriter) → it's the "bridge" that hands them to the manually-constructed filter.

```
JwtService      (@Service bean)      \
UserDetailsService (@Service bean)    } Spring injects into SecurityConfig
SecurityErrorResponseWriter (@Component bean) /
                                       ↓
         SecurityConfig passes them to new JwtAuthenticationFilter(...)
                                       ↓
                                  Filter has refs
```

---

## `SecurityErrorResponseWriter` — one method, both 401 and 403

```java
@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {
    private final ObjectMapper objectMapper;

    public void write(HttpServletResponse response, HttpStatus status,
                      String message, String path) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        ErrorResponse body = ErrorResponse.of(
            status.value(),
            status.getReasonPhrase(),
            message,
            path
        );

        objectMapper.writeValue(response.getWriter(), body);
    }
}
```

Serves:
- Filter branches (MT16b-j) → 401.
- MT17's `AuthenticationEntryPoint` → 401 (for requests that bypass our filter, like no header on protected URL).
- MT17's `AccessDeniedHandler` → 403 (authenticated but lacking required role).

**One class, every security rejection → same JSON shape.**

### Why `HttpStatus` not `int + String`

Takes `HttpStatus` enum, derives both status code (int) and reason phrase (String). Call site can't pass mismatched values.

### Why use Spring-injected `ObjectMapper`

Spring Boot auto-configures the `ObjectMapper` with the `JavaTimeModule` registered → `Instant` serializes to ISO-8601. A `new ObjectMapper()` would serialize `Instant` as a weird object.

---

## Why `GlobalExceptionHandler` can't handle these

`@RestControllerAdvice` catches exceptions **from controllers**. Filters run **before** controllers. Filter-level rejections never reach the advice. **The filter must write the response itself** — hence the writer.

---

## Interview Q&A

**Q: Why doesn't your JWT filter have `@Component`?**
**A:** Spring Boot auto-registers all `Filter` beans into the servlet filter chain. If I annotated my filter with `@Component`, it would run once there AND once in Spring Security's chain via `addFilterBefore` — double registration, filter runs twice per request. Keeping it a plain class and constructing it manually in `SecurityConfig` means it runs exactly once in Spring Security's chain. The alternative — `@Component` + `FilterRegistrationBean` with `setEnabled(false)` — works but adds moving parts.

**Q: How does your filter get its dependencies if it's not a bean?**
**A:** `SecurityConfig` is a `@Configuration` bean. Spring injects the filter's deps (`JwtService`, `UserDetailsService`, `SecurityErrorResponseWriter`) into SecurityConfig. Inside the `filterChain` bean method, I manually `new` the filter and pass those beans to its constructor. SecurityConfig is the bridge between the Spring-managed world and the manually-constructed filter.

**Q: Why does your `SecurityErrorResponseWriter` have `@Component` but the filter does not?**
**A:** The writer is a plain bean — not a servlet filter. Spring Boot's `Filter` auto-registration doesn't apply, so `@Component` doesn't cause double registration. The upside: it can be injected normally wherever needed.

**Q: Why `OncePerRequestFilter` instead of raw `Filter`?**
**A:** Guaranteed-once semantics. Servlet spec allows filters to re-run via FORWARD/INCLUDE/ASYNC dispatcher types; `OncePerRequestFilter` ensures run-once-per-request. Also unwraps the typed `HttpServletRequest`/`HttpServletResponse` so I don't manually cast.

---

## Gotchas
- `@Component` on filter without `FilterRegistrationBean(disable)` → double registration, silent, each run writes.
- Commented-out `addFilterBefore` → filter is created but never attached, dead code.
- Writer takes raw `int status + String reasonPhrase` → can mismatch (status 401, reason "Not Found"). Use `HttpStatus` to prevent drift.
- `new ObjectMapper()` instead of Spring-injected → Instant serialization breaks.
- `/api/v1/users/**` permitAll → opens every method on that path, not just POST registration.
