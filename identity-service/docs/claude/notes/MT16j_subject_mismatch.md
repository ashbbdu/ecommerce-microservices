# MT16j — Token subject vs loaded user mismatch → 401

## One-line summary
Token's `sub` claim should equal `userDetails.getUsername()` (both are the email). If not → **paranoid defense catches a corrupt flow** → 401.

---

## The scenario in plain English

By this point we have:
- `subject` — the email extracted from the token.
- `userDetails` — the user we loaded from the DB using that same email.

**In theory, they must match.** We asked the DB for the user with that email → it returned a user → that user's email should be the one we asked for.

**But in practice**, three edge cases could break this invariant:

1. **Case-sensitivity drift.** We asked for `"Alice@Example.com"`. MySQL's default collation (`utf8mb4_unicode_ci`) is **case-insensitive**, so it returned the row for `"alice@example.com"`. Now `subject != userDetails.getUsername()`. Harmless or not? Depends on the app — we might not want tokens with different capitalizations to count as the "same" user.

2. **Future `UserDetailsService` changes.** Someone later adds "search by email OR username" logic. Now `loadUserByUsername("foo@bar.com")` might return a user whose `.getUsername()` returns `"foo"` (the username column, not email). The subject suddenly doesn't match.

3. **Signing-key leak + token forgery for a user you don't own.** Attacker steals signing secret, forges a token with `sub = "admin@example.com"`. Our DB load succeeds (admin exists). Match passes trivially. **MT16j doesn't protect against this** — the attacker would craft the subject correctly. But if they got creative with normalization (sent `"Admin@example.com"` and we normalize), MT16j catches the drift.

**Honest take:** MT16j is defense-in-depth. Costs 3 lines, catches rare edge cases.

---

## The code

```java
if (!subject.equals(userDetails.getUsername())) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token subject mismatch", request.getRequestURI());
    return;
}
```

OR use `JwtService.isTokenValid` which does the same check:

```java
if (!jwtService.isTokenValid(token, userDetails)) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token subject mismatch", request.getRequestURI());
    return;
}
```

**Trade-off:**
- Direct `subject.equals(...)` — one less method call, keeps the check local.
- `jwtService.isTokenValid(...)` — reuses the service method, re-parses the token (slight overhead), hides the comparison inside the service.

**Pick:** direct `.equals()`. We already have `subject` extracted and `userDetails` loaded — the comparison is a free equality check. Going through `jwtService.isTokenValid` re-parses the token unnecessarily.

---

## Why `.equals()` not `==`

`subject` and `userDetails.getUsername()` are both `String` objects. **Never use `==` for String comparison in Java** — it compares references, not content.

- `"ash".equals("ash")` → `true` (compares characters).
- `"ash" == "ash"` → may be `true` due to string interning, but **unreliable** — new String("ash") == "ash" is `false`.

Use `.equals()` always.

**Safer against null:**
```java
Objects.equals(subject, userDetails.getUsername())   // null-safe
```

But we already null-checked `subject` in MT16f, and `userDetails.getUsername()` can't be null (would be a bug in UserDetailsService). So plain `.equals()` is fine.

---

## Order in the method

```
MT16h: load user from DB
MT16i: check account status flags
MT16j: subject match check   ← HERE
MT16k: populate SecurityContext, chain through
```

Why after MT16i (status flags)? If the account is disabled anyway, no point checking the subject match. Short-circuit on cheaper state first.

Why before MT16k (happy path)? Can't populate `SecurityContext` with a mismatched user. Fail-fast before granting authentication.

---

## Interview Q&A

**Q: Your DB load uses the token's subject. How can the loaded user's username ever not match?**
**A:** Three edge cases. (1) Case-insensitive DB collation — we query `"Alice@..."`, DB returns `"alice@..."` row, now the strings differ. (2) Future refactor to `UserDetailsService` that searches by multiple columns (email OR username) — the loaded user's `.getUsername()` could be the username column, not the email. (3) Token-normalization bugs. MT16j is defense-in-depth against this class of silent drift.

**Q: Is this check redundant given your DB lookup already used `subject` as the key?**
**A:** In today's happy path, yes — redundant. The DB load returns a user whose email IS what we asked for. But Spring's `UserDetailsService` interface signature doesn't guarantee `loadUserByUsername(x).getUsername() == x` — it just promises to return a `UserDetails`. The check pins the invariant at the filter level, independent of how `UserDetailsService` is implemented or will be implemented in the future.

**Q: Why `.equals()` instead of `==`?**
**A:** String comparison in Java requires `.equals()` for content equality. `==` compares object references, which only coincidentally returns `true` for literals via string interning. For runtime-constructed strings (DB query results, parsed tokens), `==` is unreliable and often wrong.

---

## Gotchas
- Using `==` for String comparison — reference equality, not content. **Classic Java interview trap.**
- Null safety: if `subject` is null, `.equals()` throws NPE. We null-checked in MT16f, so `subject` is guaranteed non-null here. For paranoia, use `Objects.equals(a, b)`.
- Case sensitivity: if your DB collation normalizes emails, you may need `.equalsIgnoreCase()` instead of `.equals()`. Decide once, be consistent.
- Forget `return` after write → fallthrough, response written twice → `IllegalStateException`.

---

## Test commands

Hard to trigger naturally — requires either a case-mismatch (if your DB is case-insensitive) or a custom `UserDetailsService` behavior. Build + boot clean + regression curl:

```bash
mvn clean package -DskipTests
mvn spring-boot:run
curl -i http://localhost:8081/api/v1/users/1 -H "Authorization: Bearer xxx.yyy.zzz"
# → 401 "Invalid Token" (MT16e)
```

---

## Filter shape after MT16j

```java
// MT16i: account status flags...

if (!subject.equals(userDetails.getUsername())) {
    errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                      "Token subject mismatch", request.getRequestURI());
    return;
}

// MT16k continues — the happy path
filterChain.doFilter(request, response);
```

Ten branches done. ONE to go: the happy path.
