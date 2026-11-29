# MT16c — Non-Bearer scheme → 401 "Unsupported Authorization scheme"

## One-line summary
Client sent an `Authorization` header, but it's not Bearer (e.g., `Basic xyz`, `Digest xyz`). Reject with **401 "Unsupported Authorization scheme"** directly from our filter.

---

## The scenario in plain English

HTTP supports multiple auth schemes:
- `Authorization: Basic bXk6cGFzcw==` → classic username:password (base64)
- `Authorization: Digest username=...` → MD5-based challenge/response
- `Authorization: Bearer eyJ...` → **our scheme** (JWT or OAuth-style tokens)
- `Authorization: ApiKey xyz` → API key schemes
- `Authorization: AWS4-HMAC-SHA256 ...` → AWS signature

Our API only speaks **Bearer**. If a client sends anything else, we should tell them, not silently fall through.

---

## Different from MT16a (no header)

| Scenario | Treatment |
|---|---|
| No header at all | **Pass through.** Could be legitimate anonymous (public endpoint). |
| Header exists but wrong scheme | **401.** Client attempted auth incorrectly. |

In MT16a, we don't know if the client wanted to be anonymous. In MT16c, they tried to authenticate — just wrong format. They deserve specific feedback.

---

## The code change

Replace the MT16b temporary pass-through:

```java
if (!authHeader.startsWith("Bearer ")) {
    filterChain.doFilter(request, response);           // ← MT16b: temp pass-through
    return;
}
```

With a 401 rejection:

```java
if (!authHeader.startsWith("Bearer ")) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Unsupported Authorization scheme",
                      request.getRequestURI());
    return;
}
```

**That's the only line that changes.** One-line swap: `filterChain.doFilter → errorWriter.write`.

---

## Order matters — this check comes BEFORE substring(7)

```
1. null/blank?         → pass through (MT16a)
2. starts with "Bearer "? → No → 401 "Unsupported scheme" (MT16c) ← YOU ARE HERE
3. token empty?        → 401 "Empty Bearer token" (MT16b)
4. parse token...      → MT16d onwards
```

Why: `substring(7)` on a 5-character string like `"Basic"` would throw `StringIndexOutOfBoundsException`. Checking the prefix first means we only call `substring(7)` when we know the string is at least 7 characters starting with `"Bearer "`.

---

## Why we check `"Bearer "` with a trailing space

```java
authHeader.startsWith("Bearer ")   // "Bearer " — note the space
```

Without the space, `"BearerToken123"` (no space) would match `startsWith("Bearer")` → false positive. With the space, we're confirming the exact scheme name is followed by its separator.

Downside: `"Bearer"` alone (no space, no token) fails `startsWith("Bearer ")` → caught here as "unsupported scheme" instead of "empty token." Message is less precise but same 401. Acceptable.

---

## Interview Q&A

**Q: Why not just pass through non-Bearer schemes?**
**A:** Pass-through means the request is treated as anonymous. If the endpoint is protected, Spring Security's AuthorizationFilter rejects with a generic "authentication required" message — not helpful to a client that tried to authenticate with the wrong format. Specific 401 "Unsupported Authorization scheme" lets them fix their request.

**Q: What's the difference between MT16a (no header) and MT16c (wrong scheme)?**
**A:** MT16a: client didn't attempt auth — could be a public endpoint, pass through. MT16c: client attempted auth but used the wrong format — reject with specific feedback. The distinction is "didn't try" vs. "tried wrong."

**Q: Why `"Bearer "` with a space, not just `"Bearer"`?**
**A:** The space is the scheme/token separator per RFC 6750. Without it, `"BearerToken123"` would match `startsWith("Bearer")` and we'd try to parse `"erToken123"` as a token after `.substring(6)`. The space ensures exact scheme-name matching.

---

## Gotchas
- Case sensitivity: `startsWith("Bearer ")` is strict. If client sends `"bearer xyz"` (lowercase) → doesn't match → 401. HTTP spec says schemes are case-insensitive but 99% of clients send "Bearer". Deliberate not to over-engineer.
- Order matters: this check MUST come before `substring(7)`. Reversing them crashes on short strings.
- Missing `return` after `errorWriter.write` → response committed + chain continues → `IllegalStateException`.

---

## Test commands

```bash
# Basic auth attempt → 401 "Unsupported Authorization scheme"
curl -i -X GET http://localhost:8081/actuator/health \
  -H "Authorization: Basic dXNlcjpwYXNz"

# ApiKey scheme → 401 same message
curl -i -X GET http://localhost:8081/actuator/health \
  -H "Authorization: ApiKey some-key"

# Just "Bearer" (no space, no token) → 401 (caught here as "unsupported" because no trailing space)
curl -i -X GET http://localhost:8081/actuator/health \
  -H "Authorization: Bearer"

# Bearer with space but no token → 401 "Empty Bearer token" (MT16b catches)
curl -i -X GET http://localhost:8081/actuator/health \
  -H "Authorization: Bearer "

# No header → 200 (MT16a — regression check)
curl -i -X GET http://localhost:8081/actuator/health

# Register (no header) → 201 (MT16a — regression check)
curl -i -X POST http://localhost:8081/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"email":"test300@example.com","password":"test1234password","firstName":"A","lastName":"B"}'
```

---

## What all three branches look like together after MT16c

```java
protected void doFilterInternal(...) throws ServletException, IOException {

    String authHeader = request.getHeader("Authorization");

    // MT16a
    if (authHeader == null || authHeader.isBlank()) {
        filterChain.doFilter(request, response);
        return;
    }

    // MT16c
    if (!authHeader.startsWith("Bearer ")) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                          "Unsupported Authorization scheme",
                          request.getRequestURI());
        return;
    }

    // MT16b
    String token = authHeader.substring(7).trim();
    if (token.isEmpty()) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                          "Empty Bearer token",
                          request.getRequestURI());
        return;
    }

    // MT16d-k will fill in: parse token, load user, validate, set SecurityContext.
    filterChain.doFilter(request, response);   // temp fallback until MT16k
}
```

Three branches done. 8 more to go.
