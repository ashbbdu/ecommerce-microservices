# Identity-v2 MT15 — JwtAuthenticationFilter Skeleton + SecurityErrorResponseWriter

> **Covers:** identity-v2 MT15 (filter infrastructure wired into Spring Security chain; validation branches deferred to MT16a-k).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/security/jwt/JwtAuthenticationFilter.java` + `security/SecurityErrorResponseWriter.java`.
> **Follow-up:** MT16 (11 validation branches — null header, bearer format, expired, user-not-found, etc.).

---

## Why this MT exists

MT14 built JwtService (issue + verify). But no mechanism intercepts incoming requests to extract tokens + populate SecurityContext. **MT15 builds the HTTP filter** that does this — skeleton establishes structure; MT16 adds logic.

**Why split skeleton + branches:**
- Filter has 11 distinct validation branches
- Each branch pedagogically meaningful (interview-worthy edge cases)
- Skeleton locks architecture (filter chain position, deps, class type)
- MT16 iterates on logic without touching structure

---

## Core concept 1: Servlet Filter 101

**Servlet filter** = HTTP request interceptor. Chain-of-Responsibility pattern.

```
Request → Tomcat → Filter1 → Filter2 → ... → DispatcherServlet → Controller
                                                                       ↓
                                                                    Response
                                                                       ↓
Reverse order back through filters
```

Each filter can:
- **Allow** — `filterChain.doFilter(request, response)` → next filter runs
- **Block** — don't call doFilter → chain stops here
- **Modify** — add headers, wrap request/response

### Auth = filter (not interceptor/AOP)

| Mechanism | Scope |
|---|---|
| **Filter** | BEFORE Spring MVC — HTTP level |
| **HandlerInterceptor** | AFTER filters, BEFORE controller — MVC level |
| **AOP** | Around specific method calls — business level |

Auth = filter because runs before controllers (protected endpoints never execute for unauthenticated) + works for ALL endpoints uniformly.

---

## Core concept 2: `OncePerRequestFilter` vs plain `Filter`

### Plain `jakarta.servlet.Filter`
Fires **every dispatcher invocation** — forwards, includes, error handling each trigger filter. JWT parsed multiple times per logical HTTP request.

### Spring's `OncePerRequestFilter`
Tracks "already fired" via request attribute. **Guarantees exactly once per HTTP request** regardless of forwards/includes.

Convention: auth filters ALWAYS `extends OncePerRequestFilter`.

### Interview framing
> *"`OncePerRequestFilter` Spring abstraction over plain `jakarta.servlet.Filter` — tracks 'already fired' via request attribute. Plain Filter fires on every dispatcher pass (forwards, includes, error dispatches). Auth filters MUST use OncePerRequestFilter — otherwise JWT parsed multiple times per request + potential SecurityContext inconsistency when forwarding between endpoints."*

---

## Core concept 3: NO `@Component` on filter — critical gotcha

### Problem

Spring Boot auto-registers ANY `Filter` bean at servlet container level. `@Component` on filter triggers:
- Registration 1: Boot auto-registration in Tomcat's main chain
- Registration 2: SecurityConfig's `addFilterBefore(...)` in Spring Security's chain

**Result:** filter runs TWICE per request → JWT parsed twice → SecurityContext potentially set/unset.

### Fix: no annotation, manual `new`

```java
// NO @Component
public class JwtAuthenticationFilter extends OncePerRequestFilter { ... }

// In SecurityConfig.filterChain:
JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtService, userDetailsService, errorWriter);
http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
```

Single registration = single invocation.

### Dependency injection — hybrid pattern

Since filter isn't a Spring bean, `@Autowired` doesn't work. But filter STILL gets dependencies:
1. Spring injects 3 beans into **SecurityConfig** (via `@RequiredArgsConstructor`)
2. SecurityConfig **manually passes** them to filter's constructor (via `new`)
3. Filter's `@RequiredArgsConstructor` assigns to final fields

Spring → config → manual → filter. Hybrid DI.

### Interview framing
> *"Spring Boot auto-registers `Filter` beans at servlet container level. Annotating `JwtAuthenticationFilter` with `@Component` + SecurityConfig's `addFilterBefore` = DOUBLE registration → filter runs twice. Industry pattern: don't annotate auth filters, construct manually in SecurityConfig. Workaround if annotation needed: `FilterRegistrationBean.setEnabled(false)` to disable Boot auto-registration, but cleaner to just not annotate. DI hybrid: Spring injects deps into SecurityConfig → SecurityConfig passes to filter constructor. Filter's own `@RequiredArgsConstructor` handles assignment."*

---

## Core concept 4: `addFilterBefore` placement

### Spring Security's filter chain (ordered, ~15 filters)
```
1. SecurityContextHolderFilter
2. LogoutFilter
3. UsernamePasswordAuthenticationFilter   ← we insert BEFORE this
4. RequestCacheAwareFilter
5. SecurityContextHolderAwareRequestFilter
6. AnonymousAuthenticationFilter
7. SessionManagementFilter
8. ExceptionTranslationFilter
9. AuthorizationFilter                     ← enforces URL rules
```

### Why anchor on `UsernamePasswordAuthenticationFilter`

- Industry convention
- Early enough to populate SecurityContext before AuthorizationFilter runs
- Late enough that basic infrastructure (SecurityContextHolder, CORS, etc.) ready

```java
http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
```

Even though we disabled form login (MT11), the class still exists as a reference anchor.

### Alternatives (rarely used)
- `.addFilterAfter(filter, X.class)` — after X
- `.addFilterAt(filter, X.class)` — replace X's position

`addFilterBefore` most common.

---

## Core concept 5: `SecurityErrorResponseWriter` — why dedicated class

### Problem

Filter runs BEFORE DispatcherServlet. `@RestControllerAdvice` is wired to MVC infrastructure. **Exceptions in filter DON'T flow through GlobalExceptionHandler.**

Options:
1. `response.sendError(401, "...")` → Spring Boot's default `/error` → generic ugly JSON (different shape)
2. Manual JSON writing via ObjectMapper → custom ErrorResponse shape (consistent with GlobalExceptionHandler)

### Solution

```java
@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {

    private final ObjectMapper objectMapper;   // Spring Boot auto-config'd bean

    public void write(HttpServletResponse response, HttpStatus status, String message, String path)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        ErrorResponse body = ErrorResponse.of(
            status.value(), status.getReasonPhrase(), message, path
        );
        objectMapper.writeValue(response.getWriter(), body);
    }
}
```

### Why `@Component` on THIS (unlike filter)
Not a Filter — just a helper bean. No auto-registration conflict. Standard Spring injection.

### Why inject `ObjectMapper`
- Spring Boot auto-configures with sensible defaults + `spring.jackson.*` properties applied
- Reusing ensures consistent JSON formatting across codebase
- Singleton reuse (vs `new ObjectMapper()` per request = wasteful)

### Why UTF-8 explicit
Servlet default often ISO-8859-1 (Western European) — breaks international text, emoji, currency symbols. Explicit UTF-8 avoids silent encoding issues.

### Why `HttpStatus` enum param (not int)
Type-safe + `getReasonPhrase()` built-in (401 → "Unauthorized").

### Why reuse `ErrorResponse` record
**Critical for API consistency.** Filter errors + controller errors return IDENTICAL JSON shape. Frontend has ONE parser.

### Why `writeValue(writer, body)` not manual string concat
Jackson handles escaping, type conversion (Instant → ISO-8601), null handling. Manual string concat = injection vulnerabilities, formatting bugs.

### Interview framing
> *"Servlet filter exceptions don't flow through `@RestControllerAdvice` — filters run before DispatcherServlet. Options: `response.sendError(...)` triggers Spring Boot's default `/error` with generic shape vs manual JSON writing via ObjectMapper for custom shape. Industry pattern: dedicated `SecurityErrorResponseWriter` helper bean injects ObjectMapper, writes ErrorResponse JSON consistent with GlobalExceptionHandler. Benefits: uniform error contract across filter-level + controller-level errors. UTF-8 explicit — servlet default often ISO-8859-1 breaks international text. Jackson over manual string concat prevents injection + formatting bugs."*

---

## File walkthrough

### `security/SecurityErrorResponseWriter.java`

```java
package com.commerce.identity.security;

import com.commerce.identity.common.dto.response.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public void write(HttpServletResponse response, HttpStatus status, String message, String path)
            throws IOException {
        response.setStatus(status.value());                              // HTTP status line
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);        // Content-Type header
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());     // charset for body

        ErrorResponse body = ErrorResponse.of(
            status.value(), status.getReasonPhrase(), message, path
        );
        objectMapper.writeValue(response.getWriter(), body);              // serialize + write + flush
    }
}
```

### `security/jwt/JwtAuthenticationFilter.java` (SKELETON)

```java
package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

// NO @Component — see MT15 teach: avoids double registration
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        // SKELETON — pass-through (MT16a-k add 11 validation branches)
        filterChain.doFilter(request, response);
    }
}
```

### `security/SecurityConfig.java` updates

Added:
- `@RequiredArgsConstructor` (for new injections)
- 3 `final` fields (UserDetailsService, JwtService, SecurityErrorResponseWriter)
- Manual filter construction inside `filterChain`
- `.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`
- Imports for new types (JwtService, JwtAuthenticationFilter, UsernamePasswordAuthenticationFilter)

---

## Verification results

- Register regression: 201 ✅
- Protected endpoint: 403 ✅ (filter is pass-through; no auth populated → AuthorizationFilter rejects)
- Boot clean, no errors ✅

Filter now IN chain. MT16a-k will add validation without touching this wiring.

---

## Done criteria (met)

- [x] `SecurityErrorResponseWriter` with full implementation (@Component + ObjectMapper + write method)
- [x] `JwtAuthenticationFilter` skeleton (extends OncePerRequestFilter, 3 final deps, pass-through doFilterInternal)
- [x] NO @Component on filter
- [x] SecurityConfig: @RequiredArgsConstructor + 3 injections + manual new + addFilterBefore
- [x] Register regression passes
- [x] Protected endpoints still 403 (expected; filter is pass-through)

---

## Common pitfalls (interview + personal)

### Pitfall 1: `@Component` on filter
Double registration → filter runs twice per request. Spring Boot auto-registers + SecurityConfig addFilterBefore = 2x.

### Pitfall 2: `extends Filter` instead of `OncePerRequestFilter`
Multi-invocation on dispatcher forwards → wasted JWT parsing + inconsistent SecurityContext.

### Pitfall 3: Injecting `CustomUserDetailsService` concrete
Tight coupling — JwtAuthenticationFilter can't accept OAuth2 variants. Inject `UserDetailsService` interface.

### Pitfall 4: `addFilterAfter` instead of `addFilterBefore`
SecurityContext set too late for AuthorizationFilter → auth decisions wrong.

### Pitfall 5: Forgetting `@RequiredArgsConstructor` on SecurityConfig
New fields not injected → NPE in filterChain when accessing `jwtService`/`userDetailsService`/`errorWriter`.

### Pitfall 6: `response.sendError(...)` in filter (MT16 trap)
Triggers Spring Boot's /error handler → wrong response shape. Use SecurityErrorResponseWriter instead.

### Pitfall 7: Empty SecurityErrorResponseWriter
Just `@Component public class SecurityErrorResponseWriter {}` → MT16 compile fails on `errorWriter.write(...)` calls.

### Pitfall 8: `new ObjectMapper()` instead of injecting
Fresh instance loses Spring Boot config, wastes memory. Always inject Spring Boot's auto-configured singleton.

### Pitfall 9: Missing `setCharacterEncoding("UTF-8")`
International text (emoji, non-Latin) silently corrupted. Servlet default often ISO-8859-1.

### Pitfall 10: Manual JSON string building
`"{\"status\":" + code + "}"` = injection vulnerabilities + escaping bugs. Always use ObjectMapper.

---

## Source session

- Session date: 2026-11-30
- MT: identity-service-v2 MT15 (filter skeleton + ErrorResponseWriter)
- Files built: `security/SecurityErrorResponseWriter.java`, `security/jwt/JwtAuthenticationFilter.java`
- Files modified: `security/SecurityConfig.java` (filter wiring)
- Related MASTER_PLAN entry: Phase 3, MT15 ✅
- Reference: original identity `security/jwt/JwtAuthenticationFilter.java` + `security/SecurityErrorResponseWriter.java`
