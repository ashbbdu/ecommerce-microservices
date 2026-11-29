# MT16b — "Bearer" with no actual token → 401

## One-line summary
Client sent `Authorization: Bearer   ` (Bearer, whitespace, no token). Not anonymous (they tried to auth) and not usable (nothing to parse). Reject with **401 "Empty Bearer token"** directly from our filter.

---

## Core concept

The **Bearer token scheme** (RFC 6750) is a format:
```
Authorization: Bearer <token>
```
- `Bearer ` is a fixed prefix — 7 characters (6 letters + 1 space).
- `<token>` is the actual JWT.

If the client puts "Bearer" but forgets the token, the shape is malformed. **Different from "no header at all"** (MT16a — pass through as anonymous) because here the client *tried* to send credentials and failed. They deserve a specific error, not silence.

---

## Decision tree inside the filter

```
Does header exist?                → No  → pass through (MT16a)
                                  → Yes → next check
Does it start with "Bearer "?     → No  → pass through for now (MT16c tightens)
                                  → Yes → next check
Is the part after "Bearer " empty → Yes → 401 "Empty Bearer token"   ← MT16b
after trim?                       → No  → continue (MT16d-k)
```

---

## Code shape

```java
String authHeader = request.getHeader("Authorization");

if (authHeader == null || authHeader.isBlank()) {           // MT16a
    filterChain.doFilter(request, response);
    return;
}

if (!authHeader.startsWith("Bearer ")) {                    // MT16c (temp pass-through)
    filterChain.doFilter(request, response);
    return;
}

String token = authHeader.substring(7).trim();              // 7 = len("Bearer ")
if (token.isEmpty()) {                                      // MT16b
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Empty Bearer token", request.getRequestURI());
    return;
}
```

---

## Why these specific choices

| Choice | Why |
|---|---|
| `.substring(7)` | `"Bearer "` is exactly 7 chars |
| `.trim()` | Clients sometimes send `"Bearer   abc"` with padding — strip before checking |
| `isEmpty()` after trim | After trimming whitespace, empty means no actual token |
| 401 (not 400) | Problem is auth-related, not request-malformed; stay in the 401 family for all auth failures |
| Return 401 directly from filter (not pass through) | Client tried to authenticate — they deserve specific feedback, not Spring's generic "authentication required" |

---

## Interview Q&A

**Q: What's the difference between "no Authorization header" and "Authorization: Bearer with no token"? Why do you handle them differently?**

**A (20s):** No header = anonymous request; could be legitimate (public endpoint). I let it pass through. "Bearer " with no token = client attempted auth and failed — I return 401 with a specific message so they can fix their request. Silent pass-through on malformed-but-attempted auth would mislead the client.

---

**Q: Why `.trim()` the token before checking if empty?**

**A (10s):** Clients sometimes include padding whitespace. Without trim, `"Bearer    "` would produce a 4-space token that `isEmpty()` says is NOT empty — and we'd try to parse whitespace as a JWT, hitting a confusing MalformedJwtException instead of a clear "Empty Bearer token" message.

---

**Q: Why 401 and not 400?**

**A (10s):** 400 means "I don't understand your request." 401 means "I understood but you're not authenticated." The header is syntactically valid HTTP — the issue is specifically authentication-related. Keeping all auth failures in the 401 family lets clients handle them uniformly.

---

## Gotchas

1. **Case sensitivity** — `startsWith("Bearer ")` is case-sensitive. HTTP spec says schemes are case-insensitive, but 99% of clients send "Bearer". Deliberate not to over-engineer; strict Bearer-only is fine for an internal API.
2. **Trailing fall-through** — if you forget `return;` after `errorWriter.write(...)`, the method continues and `filterChain.doFilter` runs anyway → response gets written twice → `IllegalStateException`.
3. **Order of checks matters** — can't `substring(7)` before verifying `startsWith("Bearer ")`, or you'd try to substring short/empty strings and get `StringIndexOutOfBoundsException`.

---

## Related concepts
- MT16a (null/blank header — pass through)
- MT16c (non-Bearer scheme — 401 "Unsupported Authorization scheme")
- MT17 (AuthenticationEntryPoint — formats Spring's 401s cleanly)
- RFC 6750 (Bearer Token specification)

---

## Test commands

```bash
# Bearer with no token → 401
curl -i -X GET http://localhost:8081/actuator/health -H "Authorization: Bearer "

# Bearer with only whitespace → 401 (proves .trim() works)
curl -i -X GET http://localhost:8081/actuator/health -H "Authorization: Bearer      "

# No header → 200 (regression check, MT16a path)
curl -i -X GET http://localhost:8081/actuator/health
```
