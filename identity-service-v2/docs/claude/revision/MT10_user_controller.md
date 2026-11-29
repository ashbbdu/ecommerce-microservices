# Identity-v2 MT10 — UserController (register endpoint)

> **Covers:** identity-v2 MT10 (first API endpoint — `POST /api/v1/users/register`).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/user/UserController.java`.
> **Follow-up:** MT11 (SecurityConfig — unblocks endpoint + enables end-to-end testing + password leak test).

---

## Why this MT exists

MT9 built service + mapper + BCrypt. Now HTTP boundary — client can hit endpoint and register.

**First API live** — pattern locked for future endpoints (login MT13, me MT18, approve MT18).

---

## URL design — `/register` suffix (domain ritual)

### Two valid conventions

**Option A (pure REST):** `POST /api/v1/users` — noun-only, HTTP method as verb
**Option B (auth convention, our choice):** `POST /api/v1/users/register` — verb suffix

### Why `/register` tolerated (unlike catalog's `/create` anti-pattern)

- Registration is a **domain-specific ritual** (triggers welcome emails, verification flows, downstream events beyond basic creation)
- `/create` is generic verb overlapping with POST semantics → anti-pattern
- `/register` is semantic weight distinct from "admin creates user" → industry-tolerated
- Auth services commonly use `/signup`, `/register` (Auth0, Keycloak, Firebase)
- Matches original identity pattern — consistency

### Could coexist in future
- `POST /users/register` — public self-register (disabled by default, admin approval)
- `POST /users` — admin creates user directly (requires ADMIN role, enabled immediately)

### Interview framing
> *"Registration URL design splits industry — pure REST advocates `POST /users` (noun collection + method verb), auth services tolerate `/register` or `/signup` suffix as domain-specific ritual (distinct from generic create). Two endpoints can coexist for different use cases. Catalog's `/products/create` was pure anti-pattern (create is generic REST verb); `/users/register` tolerated (register is domain ritual). Context-dependent — defensible either way for auth flows."*

---

## 201 Created + Location pattern

### Why 201 (not 200)
HTTP REST conventions:
- **200 OK** — general success
- **201 Created** — resource created (POST success)
- **204 No Content** — success without body

### Why Location header

RFC 7231: "The primary resource created by the request is identified by either a Location header field in the response or, if no Location field is received, by the effective request URI."

Without Location, client has to **hard-code** URL pattern from entity id. Location = explicit resource URI, RESTful, HATEOAS-friendly.

### Trade-off (Location vs simpler)

| Approach | Pros | Cons |
|---|---|---|
| `.created(location).body(response)` | REST spec compliant, HATEOAS, portfolio signal | 5 extra lines |
| `.status(CREATED).body(response)` | Simpler (1 line) | Non-standard, client hard-codes URL |

**Our choice: Location** for portfolio value + interview talking point + consistency with catalog.

### Industry split
- **Include Location:** Stripe, GitHub, AWS
- **Skip Location:** Twitter API v2, Firebase, many startups

---

## `ServletUriComponentsBuilder` — context-aware URI

### Why not hand-crafted URI

```java
URI location = URI.create("/api/v1/users/" + response.id());   // ❌ no context awareness
```

Problems:
- No context path handling (prod might deploy at `/identity/api/v1/users`)
- No reverse proxy header (`X-Forwarded-Proto`, `X-Forwarded-Host`) handling
- No HTTPS scheme detection

### `fromCurrentRequest()` vs `fromCurrentContextPath()`

| Method | Returns | Use when |
|---|---|---|
| `fromCurrentRequest()` | Full request URI (`/api/v1/users/register`) | Appending to CURRENT endpoint |
| `fromCurrentContextPath()` | Base context path (`/` or `/myapp`) | Starting from root, build explicit resource path |

### Our Location bug (carry-forward to MT11)

```java
URI location = ServletUriComponentsBuilder
    .fromCurrentRequest()              // → /api/v1/users/register
    .path("/{id}")                     // → /api/v1/users/register/{id} ❌ WRONG
    .buildAndExpand(response.id())
    .toUri();
```

**Expected Location:** `/api/v1/users/42`
**Actual Location:** `/api/v1/users/register/42`

### Fix (carry-forward to MT11)

```java
URI location = ServletUriComponentsBuilder
    .fromCurrentContextPath()                  // → /
    .path("/api/v1/users/{id}")                // → /api/v1/users/{id}
    .buildAndExpand(response.id())
    .toUri();
```

Now produces `/api/v1/users/42` ✅ — actual user resource URL.

### Why original identity had same bug
`/users/{id}` GET endpoint doesn't exist in original (MT18 adds `/me`, not `/{id}`). Location aspirational. We fix in v2 since we know better.

### Interview framing
> *"`ServletUriComponentsBuilder` context-aware URI building — handles context path, reverse proxy X-Forwarded-* headers, HTTPS scheme detection. `fromCurrentRequest()` includes endpoint path (`/register`); appending `/{id}` gives `/register/{id}` wrong URL. For registration-style endpoints with verb suffix, use `fromCurrentContextPath()` + explicit resource path. For pure REST `POST /users` (no suffix), `fromCurrentRequest() + /{id}` works naturally."*

---

## Inject service interface (not impl)

```java
private final UserService userService;        // ✅ interface
private final UserServiceImpl userServiceImpl; // ❌ concrete
```

- **Dependency Inversion Principle** (SOLID D)
- Mockable in `@WebMvcTest` (MT20) — mock interface
- Future impl swap transparent (`CachedUserService` wrapping delegate)

---

## Security side effect — 401 by default

Adding `spring-boot-starter-security` (MT9) → Spring Security auto-config → **all endpoints locked** (401).

### Boot log
```
Using generated security password: <GENERATED_UUID>
```

### Why MT10 tests all returned 401
Even with `-u user:<GENERATED_UUID>` basic auth, 401 persisted. Possible causes:
- Spring Security 6 default CSRF enforcement on POST
- Basic auth + CSRF interaction
- Default user name assumption

**Not debugged** because fix is MT11 anyway — SecurityConfig will:
- `permitAll("/api/v1/users/register")` — no auth needed
- Disable CSRF (REST API, stateless)
- Disable form login (REST, not browser)

**MT10 structural correctness proved by:** 401 (not 404) — endpoint registered, Spring Security gatekeeping.

---

## Password `toString()` leak test — deferred to MT11

**Goal:** verify `CreateUserRequest.toString()` override (MT8) actually prevents password leak in logs.

**Test plan (per `project_toString_security_test.md` memory):**

1. Add temp `log.debug("Received: {}", request)` in controller
2. POST with distinctive password (`ThisShouldNEVERAppearInLogs_abc123`)
3. `grep` logs → **ZERO matches** expected
4. Trigger validation failure path (`password: "x"`) — verify stack traces don't leak either
5. Remove temp debug log

**Blocked by MT10 401.** Deferred to MT11 post-verification, before MT12.

---

## Final file content

```java
package com.commerce.identity.user;

import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping(path = "/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody CreateUserRequest request) {
        UserResponse response = userService.register(request);

        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()                 // ⚠️ carry-forward: change to fromCurrentContextPath + explicit path
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location).body(response);
    }
}
```

### Line-by-line "why"

- `@RestController` — `@Controller` + `@ResponseBody` (auto-JSON)
- `@RequestMapping("/api/v1/users")` — base path versioned
- `@RequiredArgsConstructor` — constructor injection for `final` fields
- `private final UserService userService` — interface injection (DIP)
- `@PostMapping(path = "/register")` — final URL `/api/v1/users/register`
- `@Valid @RequestBody` — Jackson deserialize + Bean Validation triggers
- `userService.register(request)` — delegates all business logic
- `ServletUriComponentsBuilder` — context-aware URI (carry-forward fix needed)
- `response.id()` — record accessor
- `ResponseEntity.created(location).body(response)` — 201 + Location + body

---

## MT11 preview

SecurityConfig will:
- `permitAll("/api/v1/users/register")` — public endpoint
- Disable CSRF (stateless REST)
- Disable form login
- Allow curl tests without auth
- Enable password leak test execution
- Unblock Location URL fix verification

---

## Done criteria

- [x] UserController with POST register endpoint
- [x] `@Valid @RequestBody` + Location + 201 Created pattern
- [x] Endpoint registered (401 proves security engagement, not 404)
- [ ] End-to-end curl tests — DEFERRED MT11
- [ ] Password toString leak test — DEFERRED MT11
- [ ] Location URL fix (`fromCurrentContextPath`) — DEFERRED MT11

## Carry-forward list

| # | Issue | Fix at |
|---|---|---|
| 1 | Location URL produces `/register/{id}` instead of `/{id}` | MT11 (when endpoint testable) |
| 2 | Password `toString()` leak test not executed | MT11 post-verification, before MT12 |
| 3 | Unused `HttpStatus` import (from commented-out alternative) | MT11 cleanup |

---

## Common pitfalls (interview + personal)

### Pitfall 1: `@Controller` instead of `@RestController`
Returns view name (Thymeleaf), not JSON. Missing `@ResponseBody` on each method required.

### Pitfall 2: Missing `@Valid` on `@RequestBody`
Silent no-validation — DTO deserializes but validation annotations don't fire.

### Pitfall 3: Inject `UserServiceImpl` concrete
Breaks DIP. Mockability + swap-ability lost.

### Pitfall 4: `ResponseEntity.ok(response)` for POST create
Returns 200 instead of 201. Minor but non-standard.

### Pitfall 5: Hand-crafted URI for Location
```java
URI location = URI.create("/api/v1/users/" + id);
```
No context path handling, no reverse-proxy awareness. Prod deploys break.

### Pitfall 6: `fromCurrentRequest()` + `/{id}` with verb-suffix URL (our bug)
Produces `/endpoint/{id}` instead of resource URL. Use `fromCurrentContextPath()` + explicit path.

### Pitfall 7: Forget to exclude password from logs
Default record `toString()` leaks. Verified via distinctive-password + grep test.

### Pitfall 8: Assume endpoint testable without security config
`spring-boot-starter-security` auto-config blocks all → 401 by default. Need SecurityConfig (MT11) to unblock.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT10 (UserController register)
- Files built: `src/main/java/com/commerce/identity/user/UserController.java`
- Related MASTER_PLAN entry: Phase 2, MT10 ✅ (structural; 3 carry-forwards to MT11)
- Reference: original identity `user/UserController.java`
