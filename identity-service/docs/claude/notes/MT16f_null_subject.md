# MT16f — Subject null/blank in a valid token → 401 "Invalid JWT subject"

## One-line summary
Token parsed successfully (signature OK, not expired, well-formed) BUT the subject claim is `null` or blank. Shouldn't happen if we minted it, but a defensive guard against future bugs or externally-minted tokens.

---

## The scenario in plain English

Normal flow:
1. User logs in → we mint a token with `sub = user.email`.
2. User sends token back → `extractSubject(token)` returns `"ash@example.com"`.
3. We proceed to look up the user.

**But what if `sub` is missing or empty?** Three cases:

| Case | How it happens |
|---|---|
| Token minted elsewhere | Different system issued a token without a `sub` claim. Shouldn't happen in our system (identity-service always sets subject), but could if we trust another issuer in the future. |
| Future refactor bug | Someone edits `JwtService.issueToken()` and forgets `.subject(email)`. Tokens now parse but have no subject. All existing user logic would fail downstream. |
| Edge case attack | Attacker somehow forges a token with blank subject (requires the signing key — very unlikely). |

**Defense in depth.** Costs 3 lines; catches a class of bugs.

---

## The check

Right after the try/catch:

```java
if (subject == null || subject.isBlank()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Invalid JWT subject", request.getRequestURI());
    return;
}
```

Null-OR-blank — same pattern as MT16a. Covers both missing claim (`null`) and empty-string claim (`""` or `"   "`).

---

## Why "Invalid JWT subject" and not "Invalid Token"

**Different cause → different debug signal.**
- "Invalid Token" (MT16e) → the token itself is broken.
- "Invalid JWT subject" (MT16f) → the token is cryptographically fine but structurally missing data.

For your logs: the second message points at **token-issuance bugs**, not client-side bugs. If you see "Invalid JWT subject" in production, you investigate the signing path (did we mint tokens with no subject?), not the client. Different message surfaces the right root cause.

For the client: both are 401 and both say "re-authenticate." Different messages are mostly for operator diagnosis.

---

## Why this check comes AFTER the try/catch

Order inside the method:

```
1. Null/blank header         → pass through
2. Not Bearer scheme         → 401 "Unsupported scheme"
3. Token empty after Bearer  → 401 "Empty Bearer token"
4. Try to parse the token
   - Expired                 → 401 "Token Expired"
   - Any other JwtException  → 401 "Invalid Token"
5. Subject null/blank        → 401 "Invalid JWT subject"   ← HERE
6. (MT16g-k continues)
```

Can't check `subject` before `extractSubject` returns. The try/catch is the gate.

---

## Why not inside `JwtService`?

Could `JwtService.extractSubject` throw when subject is null?

```java
public String extractSubject(String token) {
    String s = extractClaim(token, Claims::getSubject);
    if (s == null || s.isBlank()) throw new JwtException("No subject");
    return s;
}
```

**Design choice.** Pros: centralizes the check. Cons: forces every caller to handle the exception, and the service invents its own semantic of "invalid JWT" independent from jjwt.

**We chose:** service returns whatever jjwt gives us (`null` possible). Filter decides policy. **Services return data; filters/controllers decide response.**

Same principle as not catching jjwt exceptions in the service — bubble up to the caller.

---

## Interview Q&A

**Q: When would a valid, verified JWT have no subject?**
**A:** Three cases. (1) Externally-issued tokens — if the architecture ever accepts tokens from a federated identity provider that doesn't set `sub`. (2) Refactor bug — someone editing `JwtService.issueToken` forgets `.subject(email)` → new tokens parse but have no subject. (3) An attacker with the signing key could craft one, but that's a worst-case already-breached scenario. The check is defense-in-depth against (1) and (2).

**Q: Why does MT16f have its own 401 message instead of grouping with "Invalid Token"?**
**A:** Operator diagnosis. "Invalid Token" (MT16e) signals a client-side token problem — malformed, tampered, bad signature. "Invalid JWT subject" (MT16f) signals a token-issuance problem — our minting path produced a token with no subject. Different root causes → different log messages → different investigations.

**Q: Why not throw an exception inside `JwtService.extractSubject` for null subjects?**
**A:** Services return data; filters decide policy. The service's job is to parse and return the subject (whatever it is). The filter's job is to say "null subject = reject with 401." Mixing them pulls policy into the service and forces every caller to handle an exception that may not be relevant to their use case.

---

## Gotchas
- `subject == null` ONLY won't catch `""` (empty string) — needs `.isBlank()` too.
- Forget `return` after write → response committed + chain continues → `IllegalStateException`.
- Catching this inside the try block → wrong — the try is for *parse* failures, not post-parse validation.

---

## Test commands

Hard to test cleanly without forging a token with blank subject (requires the signing key + custom minting code). Options:

**Option A — mint one in a scratch test:**
```java
@Test
void subjectCanBeBlank() {
    String badToken = Jwts.builder()
        .subject("")              // ← empty!
        .issuedAt(new Date())
        .expiration(new Date(System.currentTimeMillis() + 60000))
        .signWith(secretKey)
        .compact();
    // use in curl
}
```

**Option B — trust the code until MT16k's happy path lands, then verify in E2E.**

For MT16f we just need: `mvn clean package -DskipTests` → BUILD SUCCESS + `mvn spring-boot:run` → boots.

---

## Filter shape after MT16f

```java
String subject;
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Token Expired", request.getRequestURI());
    return;
} catch (JwtException | IllegalArgumentException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Invalid Token", request.getRequestURI());
    return;
}

if (subject == null || subject.isBlank()) {              // ← MT16f
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Invalid JWT subject", request.getRequestURI());
    return;
}

// MT16g-k continues
filterChain.doFilter(request, response);
```

Six branches done. Five to go.
