# MT16g — Expiration policy check → 401

## One-line summary
Defense against tokens WITHOUT an `exp` claim. jjwt's `parseSignedClaims` only throws `ExpiredJwtException` when `exp` is PRESENT but in the past. If a token has NO `exp` at all, jjwt lets it through — our MT16d catch never fires. MT16g closes that gap.

---

## The critical misunderstanding to clear up

**MT16d and MT16g do NOT overlap.** They catch different token states:

| Token state | Caught by |
|---|---|
| `exp` present AND in the past | **MT16d** (jjwt throws `ExpiredJwtException`) |
| `exp` **missing entirely** (claim absent) | **MT16g** (null check — jjwt lets it through) |
| `exp` present AND in the future | Neither — token continues to MT16h |

jjwt only enforces "if `exp` is present, it must be in the future." It does NOT enforce "`exp` must be present." Per the JWT spec, `exp` is **optional**.

Our policy is stricter: every token must carry an expiration. MT16g enforces that.

---

## The code

```java
Date expiration = jwtService.extractExpiration(token);
if (expiration == null || expiration.before(new Date())) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token Expired", request.getRequestURI());
    return;
}
```

Supporting method added to `JwtService`:
```java
public Date extractExpiration(String token) {
    return extractClaim(token, Claims::getExpiration);
}
```

**This is the first payoff of the generic `extractClaim` pattern from MT14.** New extractor = one line.

---

## Line-by-line walkthrough

### `Date expiration = jwtService.extractExpiration(token);`

Calls the service, which internally runs `parseSignedClaims(token)` → `.getPayload()` → `.getExpiration()`.

**What `.getExpiration()` returns:**
- Token HAS `exp` claim → returns a `Date` object.
- Token has NO `exp` claim → **returns `null`.** Reference types in Java are nullable by default; a method declared `public Date foo()` doesn't guarantee non-null.
- Token has malformed `exp` → jjwt throws during parse, we never reach this line (caught by MT16e).

### `if (expiration == null || expiration.before(new Date()))`

Two conditions in one check:
- **`expiration == null`** — this is the real work. Catches tokens without an `exp` claim.
- **`expiration.before(new Date())`** — this is dead code today (jjwt would have thrown ExpiredJwtException in MT16d before we reach here). Kept as belt-and-suspenders against future refactor bugs or jjwt version changes.

### `errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Token Expired", request.getRequestURI());`

Writes the same 401 response pattern as our other branches. "Token Expired" message — technically imprecise ("missing or past expiration" would be more exact), but functionally fine for the client.

---

## Why this matters — the attack scenario

**Compromised token with no expiration = permanent compromise.** If an attacker gets a token that never expires:
- Normal response to leak: rotate the secret, invalidate active tokens.
- With a non-expiring token: the attacker's access persists until someone notices.

Enforcing "every token must have `exp`" at the filter layer means:
- Even if your mint path is accidentally refactored to skip `.expiration(...)`, the filter rejects such tokens.
- Even if a federated/external issuer sends tokens without `exp`, we reject.
- Non-expiring tokens never cross our gate.

---

## Interview Q&A

**Q: Doesn't MT16d already catch expired tokens? Why MT16g?**
**A:** They catch different things. MT16d catches "token has `exp` claim AND it's in the past." MT16g catches "token has NO `exp` claim at all." jjwt only enforces the first case — the JWT spec treats `exp` as optional. My policy is stricter: every token must carry expiration. MT16g enforces that.

**Q: Why can `extractExpiration` return null if its signature says `Date`?**
**A:** Reference types in Java are nullable by default. A method declared to return `Date` can return `null`. jjwt's `Claims.getExpiration()` returns null when the `exp` claim is absent — standard JWT spec behavior since `exp` is optional. My filter null-checks because the type system doesn't force it.

**Q: Is the `expiration.before(new Date())` check redundant with MT16d?**
**A:** Yes, in practice. jjwt's `parseSignedClaims` already throws `ExpiredJwtException` for past-dated `exp`, caught in MT16d. The `.before(new Date())` here is defense-in-depth against hypothetical future bugs — jjwt version upgrade changing behavior, refactor skipping parse, etc. Zero cost to keep it.

---

## Gotchas
- Thinking MT16g is a duplicate of MT16d — it's not. Different states (null vs past).
- Returning "Token Expired" message for both cases — technically imprecise for the null case. Could split into "Token missing expiration" + "Token Expired," but one message simplifies client handling.
- Forgetting the `extractExpiration` method on `JwtService` — only possible because of the generic `extractClaim` helper. Without the helper, this would be another full parse method.

---

## Related
- MT14 — `JwtService` + generic `extractClaim` pattern that makes `extractExpiration` a one-liner.
- MT16d — catches `exp` in the past (ExpiredJwtException).
- MT16e — catches malformed/tampered tokens.
