# MT16e — Catch other `JwtException` + `IllegalArgumentException` → 401 "Invalid Token"

## One-line summary
Add a second catch after `ExpiredJwtException` using **multi-catch** (`JwtException | IllegalArgumentException`). Any of these = token can't be trusted. Generic 401 "Invalid Token" — client has no actionable fix.

---

## What this catches

| Exception | Thrown when |
|---|---|
| `MalformedJwtException` | Not 3 dots, invalid base64, broken JSON |
| `SignatureException` | Signature doesn't match our key (tampered) |
| `UnsupportedJwtException` | Wrong algorithm (`alg: none` attack attempt) |
| `IllegalArgumentException` | Null, empty, or whitespace token (defensive — MT16b should catch empty first) |

All **except `IllegalArgumentException`** extend `JwtException` (jjwt's family).

`IllegalArgumentException` is in `java.lang` → not in the JwtException tree → listed separately.

---

## Why one generic message

The client **can't fix** any of these:
- Malformed → their code built a broken token, hard to self-diagnose.
- Tampered → signature mismatch, someone (or they) manipulated it.
- Unsupported algo → the token's `alg` header isn't HS256; usually an attack vector (`alg: none`).
- Illegal arg → somehow a null/empty token slipped through our earlier checks.

**All actionable advice is the same: "re-authenticate (log in again)."** So one message, one 401.

**Contrast with MT16d (expired):** client CAN fix — just log in. That's why expired got its own specific message. These don't.

---

## Real-world scenarios — when each exception fires

### 1. `MalformedJwtException` — client builds a broken token

**Scenario:** Junior dev writes a mobile client that constructs the token by hand and misses a dot.

```bash
curl -H "Authorization: Bearer eyJhbGci.eyJzdWIi" /api/v1/users/1
# only 2 parts separated by one dot — needs 3 (header.payload.signature)
```

**What jjwt does:** splits token by `.` → gets 2 parts instead of 3 → throws `MalformedJwtException`.

**Realistic triggers:**
- Base64 containing invalid characters (`!`, `?`, whitespace).
- Decoded payload isn't valid JSON (random bytes).
- Four dots instead of three.
- Typo in a stored token.

**Attack vector?** No — usually a client-side bug.

---

### 2. `SignatureException` — attacker tampered with the token

**Scenario:** Attacker intercepts a user's token, decodes the payload (Base64 is readable), changes `"role": "USER"` → `"role": "ADMIN"`, re-encodes payload, keeps the original signature:

```bash
curl -H "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhIiwicm9sZSI6IkFETUlOIn0.ORIGINAL_SIG" \
  /api/v1/admin/users
```

**What jjwt does:** recomputes signature from (modified header + modified payload) using our secret key, compares with the signature attached to the token → mismatch → `SignatureException`.

**Attack vector:** **YES — classic privilege escalation attempt.** This is the core attack HMAC signatures defend against. Attacker can only produce a valid signature if they have the secret key.

**Other realistic triggers (non-attack):**
- Secret rotated server-side without reissuing tokens → old tokens signed with old key.
- Two services sharing token logic but configured with different secrets.
- Dev environment token used against prod (different secrets).

---

### 3. `UnsupportedJwtException` — the "alg: none" attack

**Scenario:** Attacker knows some old JWT libraries accept `{"alg": "none"}` headers (meaning no signature) as a bug/feature. They craft a token with that header and no signature:

```bash
# base64({"alg":"none","typ":"JWT"}).base64({"sub":"admin","role":"ADMIN"}).
curl -H "Authorization: Bearer eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0.eyJzdWIiOiJhZG1pbiIsInJvbGUiOiJBRE1JTiJ9." \
  /api/v1/admin/users
```

**What jjwt does:** our parser is `.verifyWith(secretKey)` → demands a real signed algorithm (HS256 for us). Sees `alg: none` → **refuses to accept** → `UnsupportedJwtException`.

**Attack vector:** **YES — this is one of the most famous JWT vulnerabilities historically.** jjwt protects against it by default; our setup is safe.

**Other realistic triggers:**
- Token signed with RS256 but server expects HS256 (algorithm confusion attack).
- An experimental algorithm the library doesn't support.

---

### 4. `IllegalArgumentException` — defensive guard

**Scenario:** Mostly theoretical given your MT16b `isEmpty()` check already handles this. But imagine a future refactor removes that check:

- Someone deletes MT16b thinking "parser handles empty tokens."
- `extractSubject(null)` or `extractSubject("")` reaches jjwt's `parseSignedClaims`.
- jjwt throws `IllegalArgumentException` with message like "JWT String argument cannot be null or empty."

**Attack vector?** Not usually — it's a programming error signal.

**Why we include it in the multi-catch:** defense in depth. Costs one word (`| IllegalArgumentException`), saves you if MT16b is ever accidentally removed.

---

## Attack scenarios recap

| Scenario | Exception | Is it an attack? |
|---|---|---|
| Only 2 dots in token | `MalformedJwtException` | ❌ Usually client bug |
| Payload changed, signature stale | `SignatureException` | **✅ Privilege escalation attempt** |
| `alg: none` header | `UnsupportedJwtException` | **✅ Classic JWT vuln** |
| Null/empty token | `IllegalArgumentException` | ❌ Programming error |

**Two of these four are real attack attempts.** Server logs capture the specific exception → helpful for forensics / security monitoring (eventually hook up alerting on repeated `SignatureException` from same IP). Client only gets the generic "Invalid Token" message to prevent probing.

---

## Multi-catch syntax (`|`)

```java
catch (JwtException | IllegalArgumentException ex) {
    // handle both the same way
}
```

Single catch block for multiple exception types. Equivalent to:
```java
catch (JwtException ex) { /* handler */ }
catch (IllegalArgumentException ex) { /* same handler */ }
```

But without the duplication. Added in Java 7. Rule: types in a multi-catch must **not be related by inheritance** (compiler enforces — avoids subsumption confusion).

`ExpiredJwtException` extends `JwtException`, so we can't combine them in one multi-catch. We split them into two sequential catches:

```java
try { ... }
catch (ExpiredJwtException ex) { /* specific */ }
catch (JwtException | IllegalArgumentException ex) { /* generic */ }
```

---

## Catch order — most specific first

```java
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException ex) {              // ← first (specific subclass)
    errorWriter.write(..., "Token Expired", ...);
    return;
} catch (JwtException | IllegalArgumentException ex) {   // ← second (parent + unrelated)
    errorWriter.write(..., "Invalid Token", ...);
    return;
}
```

**Why order matters:** `ExpiredJwtException` extends `JwtException`. If the broad catch came first, it would match expired tokens too, and we'd lose the specific "Token Expired" UX. **Java matches catches top-down, first match wins.**

Rule: specific exceptions above general exceptions.

---

## Why 401 (not 400)

- 400 Bad Request = "I don't understand your request syntax."
- **401 Unauthorized = "I understood but you're not authenticated."**

All these failures are auth-level, not request-syntax-level. The Authorization header is syntactically valid HTTP; the token inside is just not trustable. 401 is the correct family.

---

## The code addition

Add after the existing `ExpiredJwtException` catch:

```java
} catch (JwtException | IllegalArgumentException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Invalid Token", request.getRequestURI());
    return;
}
```

Two new imports:
```java
import io.jsonwebtoken.JwtException;
// IllegalArgumentException is in java.lang — no import needed
```

---

## Security angle — don't leak which error happened

**Deliberately generic.** Don't send the client "Signature mismatch" vs. "Malformed token" vs. "Unsupported algorithm" — reasons:
- Attackers can probe the system to learn its validation rules.
- "Signature mismatch" tells an attacker: *"my token-forging works except for signing — focus brute force on the key."*
- "Unsupported algorithm" confirms we have an algorithm whitelist, telling them to try others.

**One generic "Invalid Token" message. All forensic detail in server logs only.**

---

## Interview Q&A

**Q: Why one generic message for malformed, tampered, and bad-signature tokens?**
**A:** Two reasons. (1) UX — the client can't fix any of these; the action is the same (re-authenticate). Separate messages add no value. (2) Security — specific messages leak info to attackers probing our validation. "Signature mismatch" tells them to focus brute-force on the key; "unsupported algorithm" confirms we have a whitelist. Generic hides that.

**Q: Why can't you combine `ExpiredJwtException` and `JwtException` in one multi-catch?**
**A:** Java forbids multi-catch types related by inheritance. `ExpiredJwtException extends JwtException`, so listing both is redundant and the compiler rejects it. Standard pattern: one catch for the specific subclass, then a separate catch for the parent to cover everything else.

**Q: Why order the catches with `ExpiredJwtException` first?**
**A:** Java evaluates catch blocks top-down, first match wins. `ExpiredJwtException` is a subclass of `JwtException`. If the broad `JwtException` catch came first, it would match expired tokens too, and I'd lose the specific "please log in again" UX. Specific-above-general is the rule.

---

## Gotchas
- Including `JwtException` in the multi-catch at the end would subsume `ExpiredJwtException` if order flipped → silent UX regression.
- Catching broad `Exception` instead → swallows unrelated bugs (`NullPointerException`, etc.) → masks real problems.
- Leaking exception message to client: `ex.getMessage()` in the response → security hole. Generic constant only.
- `IllegalArgumentException` is `java.lang`, not jjwt — easy to forget it's not inside the JwtException family.

---

## Test commands

### Malformed token
```bash
curl -i http://localhost:8081/api/v1/users/1 \
  -H "Authorization: Bearer not.a.valid.jwt"
# → 401 "Invalid Token"
```

### Tampered token
Take a valid token, change one character in the signature part (after the second dot):
```bash
curl -i http://localhost:8081/api/v1/users/1 \
  -H "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhIn0.TAMPERED"
# → 401 "Invalid Token"
```

### Random garbage
```bash
curl -i http://localhost:8081/api/v1/users/1 \
  -H "Authorization: Bearer xxx"
# → 401 "Invalid Token"
```

---

## Full filter after MT16e

```java
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token Expired", request.getRequestURI());
    return;
} catch (JwtException | IllegalArgumentException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Invalid Token", request.getRequestURI());
    return;
}
```

Five of eleven branches done after MT16e. Six to go.
