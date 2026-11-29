# MT16h — User not found in DB → 401 "User not found"

## One-line summary
Token is cryptographically valid and has a good subject. **Now we actually look the user up in the database.** If they don't exist, `UserDetailsService` throws `UsernameNotFoundException` → 401.

---

## Why look up the user at all?

Token says who the user is (`sub` claim). Why not just trust that and move on?

Three reasons we MUST hit the DB:

1. **Fresh account state.** The token was minted hours or days ago. Since then:
   - User could have been **disabled** (admin revoked access).
   - User's **role could have changed** (demoted from ADMIN → USER).
   - User could have been **deleted** entirely.
   - Token claims are **stale**; DB is authoritative.

2. **Load authorities for authorization.** Downstream filters (`AuthorizationFilter`) check `hasRole('ADMIN')`. That info lives on `UserDetails.getAuthorities()`, which we build from the DB row's `role` column.

3. **Populate `SecurityContext`.** MT16k will set `SecurityContextHolder.setAuthentication(...)` with the loaded `UserDetails`. Everything after our filter — `@AuthenticationPrincipal`, `@PreAuthorize` — pulls from that.

**Key insight:** JWT proves "who claims to be this user." DB load proves "this user still exists AND is still allowed to log in."

---

## When does `UsernameNotFoundException` fire?

Scenario: Alice registers, logs in, gets a token good for 1 hour. 10 minutes later, admin deletes Alice's account. Alice's app still has the valid token. She makes a request.

Our filter:
1. Reads header ✓
2. Parses token ✓ (still cryptographically valid; signature intact)
3. Extracts subject = `"alice@example.com"` ✓
4. Expiration check passes ✓
5. **`userDetailsService.loadUserByUsername("alice@example.com")`** → `findByEmail` returns `Optional.empty()` → throws `UsernameNotFoundException`.
6. MT16h catches → 401 "User not found" → Alice knows to re-register or contact support.

Other realistic triggers:
- Database migration that drops/clears users (dev chaos).
- External SSO issued a token for a user not yet in our DB.
- Someone forged a token with a plausible email that doesn't exist in our users table.

---

## The code addition

Right after MT16g's expiration check:

```java
UserDetails userDetails;
try {
    userDetails = userDetailsService.loadUserByUsername(subject);
} catch (UsernameNotFoundException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "User not found", request.getRequestURI());
    return;
}
```

New imports:
```java
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
```

---

## Note on `hideUserNotFoundExceptions`

In MT13 (login flow), we discussed that `DaoAuthenticationProvider` has `hideUserNotFoundExceptions = true` by default — it catches `UsernameNotFoundException` and rethrows as `BadCredentialsException` for enumeration protection.

**That mechanism does NOT apply here.** We're calling `UserDetailsService.loadUserByUsername` **directly**, not through `DaoAuthenticationProvider`. The exception bubbles up unchanged — we catch it ourselves.

### Is this an enumeration leak?

Not meaningfully. By MT16h, the client has already proven they have a **cryptographically valid, non-expired token**. If they can produce a valid token for an email, they already have strong insider knowledge — probably the real user who just got deleted. No new info leaked.

Compare to the login endpoint: unknown attackers probing emails is the real enumeration risk. Here, the "attacker" is someone with a signed valid token — a much tighter threat model.

---

## Interview Q&A

**Q: Your filter already validated the token cryptographically. Why do you ALSO look up the user in the DB?**
**A:** Three reasons. (1) Token claims are stale by the time of the request — DB has authoritative current state (user could be disabled, role changed, deleted). (2) `SecurityContext` needs a `UserDetails` with authorities for downstream authorization — those come from the DB. (3) `@AuthenticationPrincipal` in controllers reads from `SecurityContext`, needs a real user object populated. The JWT proves "this user claims to exist"; the DB load proves "they still exist and are still allowed."

**Q: What happens if a user is deleted while their token is still valid?**
**A:** The token keeps parsing fine — signature is intact, expiry is in the future. But my filter's `UserDetailsService.loadUserByUsername` throws `UsernameNotFoundException` when the DB has no row. MT16h catches it and returns 401 "User not found" so the client knows to re-register or contact support.

**Q: Is throwing `UsernameNotFoundException` directly from the filter a security leak compared to the login flow?**
**A:** Not meaningfully. The login flow suppresses this exception to prevent attackers probing emails. By the time my filter catches it, the client has already produced a valid signed JWT — they're not a cold attacker. No new information is leaked.

---

## Gotchas
- Importing the wrong `UserDetails` — there's no equivalent in other packages, but IDE auto-complete can suggest unrelated types. It's `org.springframework.security.core.userdetails.UserDetails`.
- Declaring `userDetails` inside the try block → out of scope for MT16i-k which need it. Declare outside, assign inside — same pattern as `subject` in MT16d.
- Forget `return` after `errorWriter.write` → fallthrough, response committed twice → `IllegalStateException`.
- Catching broader `Exception` here → silently swallows unrelated bugs (DB connection error, repository failure). Catch `UsernameNotFoundException` specifically.

---

## Filter shape after MT16h

```java
// MT16g: expiration check
Date expiration = jwtService.extractExpiration(token);
if (expiration == null || expiration.before(new Date())) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token Expired", request.getRequestURI());
    return;
}

// MT16h — load user from DB
UserDetails userDetails;
try {
    userDetails = userDetailsService.loadUserByUsername(subject);
} catch (UsernameNotFoundException ex) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "User not found", request.getRequestURI());
    return;
}

// MT16i-k continues
filterChain.doFilter(request, response);
```

Eight branches done. Three to go: MT16i (account status), MT16j (subject mismatch), MT16k (happy path).
