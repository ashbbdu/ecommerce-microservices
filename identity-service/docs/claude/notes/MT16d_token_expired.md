# MT16d — Expired token → 401 "Token Expired"

## One-line summary
Try to extract the subject from the token. If jjwt throws `ExpiredJwtException` (because `exp < now`), reject with **401 "Token Expired"** so the client knows to log in again — not "something's wrong with your token" generically.

---

## The scenario in plain English

JWTs have an `exp` claim — the Unix timestamp after which the token should no longer be accepted. We set this at mint time (MT14, via `JwtProperties.expiration`).

Client flow:
1. Logs in Monday → gets a token valid for 1 hour.
2. Comes back Tuesday → tries to use the same token.
3. `exp` was yesterday → jjwt's `parseSignedClaims(token)` throws `ExpiredJwtException`.
4. We catch it → return **401 "Token Expired"**.

**Why specific message:** so the client's error handler can trigger a "please log in again" prompt instead of a confusing generic error.

---

## Where in the method this lands

```
MT16a: null/blank header → pass through
MT16c: not Bearer → 401
MT16b: empty token → 401
MT16d (new): try parse → catch ExpiredJwtException → 401 "Token Expired"
MT16e (next): catch other JwtExceptions → 401 "Invalid Token"
```

First time the method **actually touches the token's content** instead of just checking its shape.

---

## The code change

Replace the temporary trailing `filterChain.doFilter` with:

```java
String subject;
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException e) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token Expired", request.getRequestURI());
    return;
}

// Subject extracted; MT16e-k will add branches here.
filterChain.doFilter(request, response);   // temp fallback
```

**New import:** `io.jsonwebtoken.ExpiredJwtException`.

### Why declare `subject` outside the try block

```java
String subject;              // declared
try {
    subject = ...;           // assigned
} catch (...) { return; }

// use `subject` below   ← compiler needs the variable to exist outside the try
```

If `subject` is declared inside the try, it's out of scope on the lines that follow — can't use it in MT16e onwards. Declaring it outside the try keeps it reachable.

---

## Why only catch `ExpiredJwtException` here (not all JwtException)

jjwt throws **different exceptions for different problems**:

| Exception | Why | Our message |
|---|---|---|
| **`ExpiredJwtException`** | `exp < now` | **"Token Expired"** (MT16d) |
| `MalformedJwtException` | Not 3 dots, bad base64 | "Invalid Token" (MT16e) |
| `SignatureException` | Signature mismatch (tampering) | "Invalid Token" (MT16e) |
| `UnsupportedJwtException` | Wrong algo (`alg: none`) | "Invalid Token" (MT16e) |
| `IllegalArgumentException` | Null/empty token | "Invalid Token" (MT16e) |

**Why split expired from the rest:**
- Expired has a user-actionable fix: "log in again."
- The others usually mean "something's seriously wrong — reload or complain to support."
- Different messages → better UX.

**All extend `JwtException`** — but we catch `ExpiredJwtException` first (more specific) so Java's exception matching picks it over the generic catch in MT16e.

---

## Why `isTokenValid` doesn't check expiry manually

Reminder from MT14: `isTokenValid` doesn't call `expiration.after(new Date())`. Why? Because `parseSignedClaims` (inside `extractSubject` → `extractClaim`) **already throws** on expired tokens. By the time code after `extractSubject` runs, the token is non-expired.

**MT16d catches the throw.** Everything after MT16d assumes the token has survived expiry check.

---

## Interview Q&A

**Q: Why do you catch `ExpiredJwtException` specifically instead of a generic `JwtException`?**
**A:** Expired tokens have a user-actionable fix — "please log in again." Other JWT failures (malformed, bad signature, tampered) usually mean something's seriously wrong. Different messages give the client better UX. I catch `ExpiredJwtException` first (more specific), then fall through to the generic `JwtException` catch for everything else.

**Q: Where does jjwt actually detect expiration?**
**A:** Inside `parseSignedClaims(token)` — the library checks `exp < now` as part of validation. I never manually compare `claims.getExpiration()` to the current date because jjwt already does it. Writing that check manually would be dead code — if the token's expired, the parse already threw before I could reach the check.

**Q: Why declare `subject` outside the try block?**
**A:** Java scoping. If I declare the variable inside the try, it's out of scope on the lines after. Since MT16e-k will use `subject` to load the user, it needs to exist at that scope level. Declaring outside, assigning inside, is the standard pattern.

---

## Gotchas
- Forget `return` in the catch → response written + chain continues → `IllegalStateException`.
- Catch `Exception` broadly instead of `ExpiredJwtException` specifically → lose the "please log in again" UX; everything collapses to "Invalid Token."
- Forget to declare `subject` outside the try → compile error on MT16e-k.
- Importing the wrong `ExpiredJwtException` (there's one in `javax` namespaces for other libraries) → make sure it's `io.jsonwebtoken.ExpiredJwtException`.

---

## Test commands

### Produce a token that expires in 1 second

Temporarily change `jwt.expiration=1s` in `application-dev.properties`, restart app, then:
```bash
# Login to get a short-lived token
TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"your-enabled-user@example.com","password":"your-password"}' | jq -r '.email')
# (replace .email with .accessToken once MT14's login response includes the token — for now you'll need to mint one manually or wait for MT after login returns token)

# Wait 2 seconds
sleep 2

# Try to use it on a protected endpoint
curl -i http://localhost:8081/api/v1/users/1 -H "Authorization: Bearer $TOKEN"
# Expected: 401 "Token Expired"
```

Reset `jwt.expiration=1h` after testing.

**For now (before login returns a token):** you can test by hand-crafting an expired JWT with the right secret, or just trust the code until MT14's login response includes the token (that's a later refactor).

---

## Final filter shape after MT16d

```java
protected void doFilterInternal(HttpServletRequest request,
                                HttpServletResponse response,
                                FilterChain filterChain) throws ServletException, IOException {

    String authHeader = request.getHeader("Authorization");

    if (authHeader == null || authHeader.isBlank()) {           // MT16a
        filterChain.doFilter(request, response);
        return;
    }

    if (!authHeader.startsWith("Bearer ")) {                    // MT16c
        errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                          "Unsupported Authorization scheme",
                          request.getRequestURI());
        return;
    }

    String token = authHeader.substring(7).trim();
    if (token.isEmpty()) {                                      // MT16b
        errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                          "Empty Bearer token",
                          request.getRequestURI());
        return;
    }

    String subject;
    try {                                                       // MT16d
        subject = jwtService.extractSubject(token);
    } catch (ExpiredJwtException e) {
        errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                          "Token Expired",
                          request.getRequestURI());
        return;
    }

    // MT16e-k continues
    filterChain.doFilter(request, response);    // temp
}
```
