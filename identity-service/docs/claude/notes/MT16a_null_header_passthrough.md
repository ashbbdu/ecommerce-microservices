# MT16a — Null/blank Authorization header → pass through

## One-line summary
If the request has no `Authorization` header (or it's whitespace-only), the filter does nothing JWT-related — forwards the request down the chain. Spring Security's `AuthorizationFilter` decides public-vs-protected.

---

## The scenario in plain English

Not every request carries a JWT. Examples:
- `POST /api/v1/users` — registering for the first time (no token yet).
- `POST /api/v1/auth/login` — the whole point is to **get** a token.
- `GET /actuator/health` — load balancer health probe.

For these: **no `Authorization` header at all.** Our filter should just step aside.

---

## The code

```java
String authHeader = request.getHeader("Authorization");

if (authHeader == null || authHeader.isBlank()) {
    filterChain.doFilter(request, response);
    return;
}
```

Two words to understand:
- `filterChain.doFilter(request, response)` — "hand to the next filter."
- `return` — "my work is done, don't execute code below me."

Without the `return`, we'd fall through to future branches that would try to parse a nonexistent token.

---

## Why null OR blank, not just null

A client could send `Authorization:   ` (whitespace header). It's a header technically, but useless.

- `authHeader == null` → header never set.
- `.isBlank()` → header exists but is empty or whitespace-only.

Both should pass through. Same reasoning.

---

## Who decides "allow or reject" if we pass through?

**Spring Security's `AuthorizationFilter`.** It reads `SecurityConfig`:
```java
.requestMatchers(HttpMethod.POST, "/api/v1/users").permitAll()
.requestMatchers("/api/v1/auth/**").permitAll()
.requestMatchers("/actuator/health").permitAll()
.anyRequest().authenticated()
```

- No header + public endpoint → **200/201** (request succeeds).
- No header + protected endpoint → **401** via MT17's `AuthenticationEntryPoint` (which produces our clean JSON once MT17 lands; before that, Spring's default empty body).

**Our filter stays out of this decision.** It only knows "parse tokens." Public/protected is `SecurityConfig`'s domain.

---

## Decision tree (where MT16a fits)

```
Request enters our filter
  ↓
Does Authorization header exist?
  ├── NO → pass through (MT16a) ← YOU ARE HERE
  └── YES → does it start with "Bearer "?
             ├── NO → reject with 401 (MT16c)
             └── YES → extract token, validate (MT16b-k)
```

MT16a is the first and simplest branch. Everything else assumes "yes, there IS a header."

---

## Why NOT reject with 401 here

Because "no header" is **not a client error.** It's how anonymous requests look. Only *protected* endpoints need auth, and that's `SecurityConfig`'s rule — not our filter's.

If we returned 401 for all no-header requests, we'd break registration (no token yet) and health checks (public).

---

## Interview Q&A

**Q: Walk me through MT16a — the first branch of your JWT filter.**
**A:** Simple: read the Authorization header. If null or blank, call `filterChain.doFilter(request, response); return;` — pass the request to the next filter without touching `SecurityContext`. The downstream Spring Security `AuthorizationFilter` then decides public-vs-protected based on my `SecurityConfig` rules. If protected, Spring's `AuthenticationEntryPoint` responds 401. If public, the request reaches the controller.

**Q: Why not treat "no header" as a 401?**
**A:** Many legitimate requests have no header — registration, login, health checks. Only protected endpoints require auth, and `SecurityConfig` is the single source of truth for that. The filter's job is "parse tokens when present"; "require auth" is Spring Security's `AuthorizationFilter`.

**Q: Why `isBlank()` AND `null`?**
**A:** `null` = header was never sent. `isBlank()` = header sent but empty or whitespace-only. Both are equivalent for us (no usable token). Covering both prevents an edge case where a client sends `Authorization: ` and we try to parse whitespace as a token.

---

## Gotchas
- Forget `return` after `doFilter` → fall through to token-processing code → NPE or `StringIndexOutOfBoundsException`.
- Return 401 instead of pass-through → breaks all public endpoints that don't need auth.
- `authHeader.isEmpty()` vs `isBlank()` → `isEmpty()` is only `""`; `isBlank()` also catches whitespace. Use `isBlank()`.

---

## Test commands

```bash
# Public endpoint without header → 200
curl -i http://localhost:8081/actuator/health

# Registration without header → 201 (MT16a passes through, controller runs)
curl -i -X POST http://localhost:8081/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"email":"user@example.com","password":"test1234password","firstName":"A","lastName":"B"}'

# Protected endpoint without header → 401 (via Spring Security, not our filter)
curl -i http://localhost:8081/api/v1/users/1
```
