# MT16i — Account status checks → 401

## One-line summary
User exists in DB. Now check the four `UserDetails` status flags: `isEnabled`, `isAccountNonLocked`, `isAccountNonExpired`, `isCredentialsNonExpired`. Any false → 401 with the specific reason.

---

## The four flags

Remember from MT12 (`CustomUserDetails`):

```java
@Override public boolean isAccountNonExpired()  { return true; }
@Override public boolean isAccountNonLocked()   { return true; }
@Override public boolean isCredentialsNonExpired() { return true; }
@Override public boolean isEnabled()            { return user.isEnabled(); }
```

| Flag | What `false` means | Our wiring today |
|---|---|---|
| **`isEnabled()`** | Admin-disabled / awaiting approval | **`user.isEnabled()`** from DB column |
| `isAccountNonExpired()` | Past account expiry date | Hardcoded `true` (no expiry feature) |
| `isAccountNonLocked()` | Locked after N failed logins | Hardcoded `true` (no lockout) |
| `isCredentialsNonExpired()` | Password past rotation deadline | Hardcoded `true` (no rotation) |

**Only `isEnabled()` is "live" today.** The other three are placeholders for future features.

---

## Why check all four anyway?

Three reasons, in order of weight:

1. **Future-proofing.** Phase 6 (MT29) adds account lockout. The day we wire `isAccountNonLocked()` to a real DB column, the filter already enforces it — no filter change needed. **Add the check now while the context is fresh.**

2. **Defense in depth.** If a future refactor accidentally sets `isEnabled()` to `return true;` (hardcode bug), the OTHER flags still protect you. Each check is a separate gate.

3. **Reference project parity.** The task-management reference includes all four. Consistency reduces review surprise.

**Trade-off:** three of the four checks are dead code today. Zero cost (no DB calls, just field reads). Acceptable.

---

## Where this check sits

Right after MT16h loads the user:

```java
UserDetails userDetails;
try {
    userDetails = userDetailsService.loadUserByUsername(subject);
} catch (UsernameNotFoundException ex) { ... return; }

// MT16i — account status flags
if (!userDetails.isEnabled()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is disabled", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonLocked()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is locked", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonExpired()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is expired", request.getRequestURI());
    return;
}
if (!userDetails.isCredentialsNonExpired()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Credentials have expired", request.getRequestURI());
    return;
}
```

Four if-blocks, each with its own message. Clear which gate rejected the request → easier logs + support.

---

## Could we collapse into one check?

Yes:
```java
if (!userDetails.isEnabled() || !userDetails.isAccountNonLocked()
    || !userDetails.isAccountNonExpired() || !userDetails.isCredentialsNonExpired()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED, "Account not accessible", path);
    return;
}
```

**Why we don't:** one combined message loses the specific reason. "Account not accessible" tells support nothing; "Account is locked" tells them which gate fired → they investigate lockout logic, not disabled flag. Specific messages = faster triage.

---

## Why the names are "non-expired," "non-locked"

Spring Security's convention: all `isXxx()` return `true` when the account is **okay**. So:
- `isAccountNonExpired() = true` → account is NOT expired → good.
- `isAccountNonExpired() = false` → account IS expired → reject.

Reads awkward but keeps the "true = healthy" invariant across all four.

**Our filter checks the inverse:** `if (!userDetails.isAccountNonExpired())` → "if NOT (account non-expired)" → "if account IS expired" → reject.

Double negatives. Classic Spring Security.

---

## What differs from login (`AuthenticationManager`)

In MT13, `AuthenticationManager.authenticate()` ran the same four checks and threw specific exceptions:
- `isEnabled=false` → `DisabledException`
- `isAccountNonLocked=false` → `LockedException`
- etc.

**Why don't we throw those here?** Three reasons:

1. The manager is for the **login flow** (verify credentials + flags). This is the **JWT filter** (verify tokens + flags). Different code path, different stage.
2. We're already authenticated via the token; we just need the status gate. No need to go through the manager.
3. Our filter writes the response directly via `errorWriter` → no exceptions to handle.

Both check the same flags for the same reason — enforce account policies. Just at different lifecycle points.

---

## Interview Q&A

**Q: Why do you have four separate if-blocks instead of one combined check?**
**A:** Operator diagnosis. One combined message ("account not accessible") tells support nothing. Four specific messages tell them exactly which gate fired — disabled vs locked vs expired vs credentials-expired — so they investigate the right subsystem. Specific logs = faster incident triage.

**Q: Three of your four checks are hardcoded `true` in `CustomUserDetails`. Why keep them?**
**A:** Future-proofing + defense-in-depth. Phase 6 will add lockout; wiring the DB column to `isAccountNonLocked()` won't need a filter change — the check is already there. Also, if a bug ever flips `isEnabled()` to a hardcoded `true`, the other three still gate. Zero runtime cost — just field reads, no DB calls.

**Q: Your login flow throws `DisabledException` for the same check. Why does the filter use direct response writing instead?**
**A:** Different code paths. Login goes through `AuthenticationManager`, which converts flag failures to typed exceptions. The filter is called per-request on a token that's already authenticated — I just need to enforce the gate quickly. Direct `errorWriter.write` is simpler and avoids re-entering the exception/handler machinery.

---

## Gotchas
- Double negatives: `!userDetails.isAccountNonExpired()` — read it as "account IS expired." Easy to flip in a hurry.
- Order of the four checks doesn't functionally matter (all return 401), but keep a consistent order — matches the mental model.
- Forget `return` after any write → next check or `filterChain.doFilter` fires → `IllegalStateException`.
- Catching flag failures as exceptions here would duplicate Spring's `AuthenticationManager` behavior — not needed in a stateless filter.

---

## Test commands

### Disabled user
```bash
# 1. Create a user
curl -X POST http://localhost:8081/api/v1/users ...

# 2. In MySQL, keep enabled = false (default)

# 3. Mint a token for that user (via login — but login currently throws DisabledException
#    because of MT13's manager-based flow). Workaround until MT16k end-to-end:
#    - Temporarily set enabled = true in DB
#    - Login to get token
#    - Set enabled = false in DB
#    - Use token on a protected endpoint

curl -i http://localhost:8081/api/v1/users/1 -H "Authorization: Bearer $TOKEN"
# → 401 "Account is disabled"
```

### Build + boot regression
```bash
mvn clean package -DskipTests
mvn spring-boot:run

curl -i http://localhost:8081/api/v1/users/1 -H "Authorization: Bearer xxx.yyy.zzz"
# → 401 "Invalid Token" (MT16e)
```

---

## Filter shape after MT16i

```java
UserDetails userDetails;
try {
    userDetails = userDetailsService.loadUserByUsername(subject);
} catch (UsernameNotFoundException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "User not found", request.getRequestURI());
    return;
}

// MT16i — account status flags
if (!userDetails.isEnabled()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is disabled", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonLocked()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is locked", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonExpired()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Account is expired", request.getRequestURI());
    return;
}
if (!userDetails.isCredentialsNonExpired()) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Credentials have expired", request.getRequestURI());
    return;
}

// MT16j-k continues
filterChain.doFilter(request, response);
```

Nine branches done. Two to go.
