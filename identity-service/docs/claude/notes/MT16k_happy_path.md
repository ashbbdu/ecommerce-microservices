# MT16k — Happy path: populate `SecurityContext`, chain through

## One-line summary
Every check passed. **Build an authenticated `Authentication` token, put it in `SecurityContextHolder`, call `chain.doFilter`.** The whole 11-branch filter was built for this moment.

---

## What this unlocks

Before MT16k runs:
- Spring Security's `SecurityContext` is **empty** for this request (stateless API — the context is per-request).

After MT16k runs:
- `SecurityContextHolder.getContext().getAuthentication()` returns our authenticated token.
- Downstream filters see "yes, this user is authenticated."
- Controllers can use `@AuthenticationPrincipal CustomUserDetails principal`.
- `@PreAuthorize("hasRole('ADMIN')")` can gate methods.
- `AuthorizationFilter` compares the user's authorities against `requestMatchers()` rules → request is allowed or 403.

**This is the payoff.** The filter has transformed "request with a Bearer token" into "authenticated user visible to all downstream Spring Security code."

---

## The code

Right after the subject-match check (and replacing the temporary `filterChain.doFilter` at the end):

```java
UsernamePasswordAuthenticationToken authentication =
    UsernamePasswordAuthenticationToken.authenticated(
        userDetails,                       // the principal
        null,                              // credentials — null because we've already validated
        userDetails.getAuthorities()       // roles for authorization checks
    );
authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

SecurityContextHolder.getContext().setAuthentication(authentication);

filterChain.doFilter(request, response);
```

New imports:
```java
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
```

---

## Line-by-line walkthrough

### Line 1: declare and construct the authentication token

```java
UsernamePasswordAuthenticationToken authentication =
    UsernamePasswordAuthenticationToken.authenticated(
        userDetails, null, userDetails.getAuthorities()
    );
```

**What this does:** builds an **authenticated** `Authentication` object — a Spring Security data holder that represents "this user is logged in with these roles."

Each piece explained:

- **`UsernamePasswordAuthenticationToken`** — a specific implementation of Spring's `Authentication` interface. "Username/password" is historical; the name doesn't mean we only use it for form login. For JWT APIs it's still the standard carrier for authentication state. Spring recognizes it in all its downstream filters.

- **`.authenticated(...)` static factory method** — produces an authenticated token. Alternative is `.unauthenticated(...)` which produces an unauthenticated token (used in MT13 for login). Named factories are clearer than constructors because the method name states intent.
  - *Why not `new UsernamePasswordAuthenticationToken(...)`?* The 3-arg constructor was deprecated in Spring Security 6+ because it was easy to confuse with the 2-arg form (unauthenticated input). Factory methods made the intent explicit at the call site.

- **First argument `userDetails`** — the **principal**. This is the object Spring stores as "who the user is." Downstream code reads it via `authentication.getPrincipal()` or Spring injects it with `@AuthenticationPrincipal`. We pass our `CustomUserDetails` here (which wraps `UserEntity`).

- **Second argument `null` (credentials)** — spot where the password/token would go. **We pass `null` on purpose.** Spring Security convention: once authenticated, erase credentials. Keeping the raw token here means it may show up in logs, error pages, debugger output, serialized state — all leak risks. The authenticated principal is sufficient for downstream code; the credential has served its purpose.

- **Third argument `userDetails.getAuthorities()`** — the user's granted authorities. For us this is `[ROLE_USER]` or `[ROLE_ADMIN]` built by our `CustomUserDetails.getAuthorities()`. **This is what Spring Security's authorization filters read.** When `@PreAuthorize("hasRole('ADMIN')")` runs, it looks at these authorities. If this list is empty or wrong, authorization always fails.

### Line 2: attach HTTP request metadata to the token

```java
authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
```

**What this does:** attaches extra context about the HTTP request (primarily the client's IP address) to the authentication object. Optional metadata — nothing in Spring Security requires it.

Each piece explained:

- **`WebAuthenticationDetailsSource`** — a tiny factory class whose only job is to construct `WebAuthenticationDetails` objects from an `HttpServletRequest`. Spring provides it as a convenience; you could manually `new WebAuthenticationDetails(request)` yourself.

- **`.buildDetails(request)`** — reads the request and produces a `WebAuthenticationDetails` object containing:
  - `remoteAddress` — the client's IP (`request.getRemoteAddr()`).
  - `sessionId` — the HTTP session ID (null for us because `SessionCreationPolicy.STATELESS`).
  - Returns the populated details object.

- **`authentication.setDetails(...)`** — stashes the details object inside the authentication token. The `Authentication` interface has a field of type `Object` for "any extra context about this authentication." The field is populated here, read later by any code that wants the IP.

**Why we bother:**
1. **Audit logging** — "user X did Y from IP Z." Enables incident forensics later.
2. **Rate limiting by user+IP** — block abuse without blocking legitimate retries from a different device.
3. **Suspicious-activity signals** — "login from India at 10am, now requests from Russia at 11am" → flag.
4. **Convention** — Spring Security's own filters set this on auth tokens. Our custom filter matching the pattern = looks idiomatic.

**What happens if omitted:** everything still works. `authentication.getDetails()` returns `null`. Our filter doesn't fail. Spring Security doesn't complain. You just lose the IP metadata for logging/monitoring.

**Later usage (preview):**
```java
Authentication auth = SecurityContextHolder.getContext().getAuthentication();
WebAuthenticationDetails details = (WebAuthenticationDetails) auth.getDetails();
String clientIp = details.getRemoteAddress();   // "192.168.1.5"
log.info("User {} did {} from {}", auth.getName(), action, clientIp);
```

### Line 3: store the authentication in SecurityContextHolder

```java
SecurityContextHolder.getContext().setAuthentication(authentication);
```

**What this does:** publishes our newly-built authentication to Spring Security's thread-local store. From this moment on, any code running in this request thread sees "the user is authenticated."

Each piece explained:

- **`SecurityContextHolder`** — Spring Security's static entry point to the current thread's `SecurityContext`. Internally backed by a `ThreadLocal<SecurityContext>` (by default). The holder itself is a utility class with static methods — no instance needed.

- **`.getContext()`** — returns the `SecurityContext` for the current thread. The `SecurityContext` is a lightweight wrapper around a single `Authentication` object. Think of it as a one-slot container.

- **`.setAuthentication(authentication)`** — puts our authenticated token into that slot. **This is the single most important line in the whole filter.** Without it, no downstream code knows the user is authenticated, and every protected endpoint returns 401.

**Why ThreadLocal?** Each incoming HTTP request is handled by one Tomcat worker thread. Thread-local storage lets any code in the current request access "who's authenticated" without having to pass it as a method parameter. The alternative (passing it everywhere) would require every method signature to accept an `Authentication` — unmaintainable.

**Thread cleanup:** Spring Security clears the ThreadLocal at the end of each request (via `SecurityContextPersistenceFilter` or its stateless equivalent in SB 6+). This prevents the next request handled by the same worker thread from seeing stale authentication from the previous one.

**Common pitfall:** if you build the authentication but forget this line, the filter runs successfully but Spring Security's authorization layer sees an empty `SecurityContext` and 401s every protected request. The user's logs show "filter ran" but "request rejected" — confusing bug.

### Line 4: continue to the next filter in the chain

```java
filterChain.doFilter(request, response);
```

**What this does:** hands the request to the next filter in Spring Security's chain. Eventually the request reaches `DispatcherServlet` → controller.

Each piece explained:

- **`filterChain`** — the `FilterChain` parameter passed to our `doFilterInternal` method. It's a representation of "the remaining filters after this one."

- **`.doFilter(request, response)`** — tells the chain to continue. **This is NOT a recursion into ourselves** — it moves one step forward in the chain to the next filter.

**Without this line:** the request stops here. No controller runs. Client eventually times out.

**With this line, after SecurityContext is set:** downstream filters see the populated context. `AuthorizationFilter` checks `requestMatchers()` rules → sees the user has the required authorities → allows. Controller runs. Response goes back.

**Side note on `return` after `doFilter`:** we don't need an explicit `return` here because `doFilter` is the last line of the method. Earlier branches (16a-j) use `return` because they short-circuit — they don't continue the chain. The happy path IS continuing the chain, so no `return` is needed.

---

## Summary of the four lines

| Line | Purpose | What happens if omitted |
|---|---|---|
| 1 — build authentication | Create Spring's representation of "user is authenticated with roles X, Y" | Nothing to put in SecurityContext |
| 2 — attach details | Add IP + session metadata for logging/monitoring | Lose observability; auth still works |
| 3 — set in SecurityContextHolder | **The critical line** — publish auth to the request's thread-local | Everything downstream 401s |
| 4 — chain through | Continue to next filter | Request hangs, controller never runs |

**If you had to pick ONE line that matters most: line 3.** Lines 1-2 build the token, line 4 moves the request forward. Line 3 is where authentication actually "takes effect."

---

## Why `null` for credentials

Spring Security's convention: **once authenticated, erase credentials.** Reasons:
- The token/password served its purpose; keeping it in memory risks accidental logging or leakage via a stack trace / error page.
- Downstream code should never need the credential — it has the authenticated principal.

Our token's actual password (plaintext) isn't in the authentication anyway — we received a JWT, not a password. But the convention is maintained: pass `null`.

---

## How `@AuthenticationPrincipal` works (MT18 preview)

With `SecurityContext` populated, future controller:

```java
@GetMapping("/me")
public UserResponse getMe(@AuthenticationPrincipal CustomUserDetails principal) {
    return userMapper.toResponse(principal.getUser());
}
```

Spring's argument resolver reads `SecurityContextHolder.getContext().getAuthentication().getPrincipal()` and binds it to the parameter. The whole chain works because MT16k put the principal there.

If MT16k didn't populate SecurityContext, `@AuthenticationPrincipal` would resolve to `null` → NPE on `principal.getUser()`.

---

## Interview Q&A

**Q: What's the single most important thing your JWT filter does on the happy path?**
**A:** Build a `UsernamePasswordAuthenticationToken.authenticated(...)` and call `SecurityContextHolder.getContext().setAuthentication(it)`. Without that line, Spring Security's authorization layer has no idea the user is authenticated, and every protected endpoint 401s. Everything else in the filter — token parsing, user loading, status checks — serves the goal of correctly producing that one line's inputs.

**Q: Why do you pass `null` for credentials in the authenticated token?**
**A:** Spring Security's convention: once authenticated, erase credentials. The authentication token lives in `SecurityContextHolder` for the entire request, and it may be logged, serialized, or passed around; keeping the plaintext credential around is a leak risk. The authenticated principal is sufficient for downstream code.

**Q: Explain the role of `SecurityContextHolder` in your flow.**
**A:** It's a thread-local store. My filter sets the authentication, downstream filters and the controller read it via `@AuthenticationPrincipal` or direct access. Spring Security clears the ThreadLocal at request end, so stateless requests don't leak auth between threads. This is why my `SecurityConfig` uses `SessionCreationPolicy.STATELESS` — the context is populated per-request from the JWT, not persisted via session.

**Q: Why `authenticated()` factory and not `new UsernamePasswordAuthenticationToken(...)`?**
**A:** Spring Security 6+ deprecated the raw constructors because the 2-arg and 3-arg forms were visually similar but semantically opposite (unauthenticated vs authenticated input). Factory methods (`unauthenticated()` / `authenticated()`) are self-documenting — reader knows the intent at the call site.

---

## Gotchas
- Pass credentials (non-null) instead of `null` → credential sits in SecurityContext for the request lifecycle → logs, error pages, debugger output may leak it.
- Forget `SecurityContextHolder.getContext().setAuthentication(...)` → everything downstream 401s even though the token was valid. Classic "my filter runs but auth doesn't work" bug.
- Use `new UsernamePasswordAuthenticationToken(principal, credentials, authorities)` directly → works but deprecated. Prefer `.authenticated(...)` factory.
- Forget `filterChain.doFilter(request, response)` at the end → request hangs. The whole point of the happy path is to continue — don't short-circuit.
- Set details after setting authentication, in a different order → fine mechanically, but by convention set details first then push to SecurityContextHolder.

---

## The final filter — all 11 branches

```java
@Override
protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                 FilterChain filterChain) throws ServletException, IOException {

    String authHeader = request.getHeader("Authorization");

    if (authHeader == null || authHeader.isBlank()) {              // MT16a
        filterChain.doFilter(request, response);
        return;
    }

    if (!authHeader.startsWith("Bearer ")) {                        // MT16c
        errorWriter.write(response, UNAUTHORIZED, "Unsupported Authorization scheme", request.getRequestURI());
        return;
    }

    String token = authHeader.substring(7).trim();
    if (token.isEmpty()) {                                          // MT16b
        errorWriter.write(response, UNAUTHORIZED, "Empty Bearer token", request.getRequestURI());
        return;
    }

    String subject;
    try {
        subject = jwtService.extractSubject(token);
    } catch (ExpiredJwtException ex) {                              // MT16d
        errorWriter.write(response, UNAUTHORIZED, "Token Expired", request.getRequestURI());
        return;
    } catch (JwtException | IllegalArgumentException ex) {          // MT16e
        errorWriter.write(response, UNAUTHORIZED, "Invalid Token", request.getRequestURI());
        return;
    }

    if (subject == null || subject.isBlank()) {                     // MT16f
        errorWriter.write(response, UNAUTHORIZED, "Invalid JWT subject", request.getRequestURI());
        return;
    }

    Date expiration = jwtService.extractExpiration(token);          // MT16g
    if (expiration == null || expiration.before(new Date())) {
        errorWriter.write(response, UNAUTHORIZED, "Token Expired", request.getRequestURI());
        return;
    }

    UserDetails userDetails;
    try {
        userDetails = userDetailsService.loadUserByUsername(subject);
    } catch (UsernameNotFoundException ex) {                        // MT16h
        errorWriter.write(response, UNAUTHORIZED, "User not found", request.getRequestURI());
        return;
    }

    if (!userDetails.isEnabled()) {                                 // MT16i (part 1)
        errorWriter.write(response, UNAUTHORIZED, "Account is disabled", request.getRequestURI());
        return;
    }
    if (!userDetails.isAccountNonLocked()) {                        // MT16i (part 2)
        errorWriter.write(response, UNAUTHORIZED, "Account is locked", request.getRequestURI());
        return;
    }
    if (!userDetails.isAccountNonExpired()) {                       // MT16i (part 3)
        errorWriter.write(response, UNAUTHORIZED, "Account is expired", request.getRequestURI());
        return;
    }
    if (!userDetails.isCredentialsNonExpired()) {                   // MT16i (part 4)
        errorWriter.write(response, UNAUTHORIZED, "Credentials have expired", request.getRequestURI());
        return;
    }

    if (!subject.equals(userDetails.getUsername())) {               // MT16j
        errorWriter.write(response, UNAUTHORIZED, "Token subject mismatch", request.getRequestURI());
        return;
    }

    // MT16k — happy path
    UsernamePasswordAuthenticationToken authentication =
        UsernamePasswordAuthenticationToken.authenticated(
            userDetails, null, userDetails.getAuthorities()
        );
    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
    SecurityContextHolder.getContext().setAuthentication(authentication);

    filterChain.doFilter(request, response);
}
```

**Eleven branches. Each a conscious security decision.** This is the whole phase in one method.
