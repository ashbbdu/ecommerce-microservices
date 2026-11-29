# MT13 — Login flow via `AuthenticationManager`

## One-line summary
`AuthController.login` → `AuthService.login` → `authenticationManager.authenticate(unauthenticated token)`. Spring Security handles the credential check, timing equalization, and status-flag checks. Service returns `UserResponse`. JWT comes in MT14.

---

## The pipeline

```
POST /api/v1/auth/login { email, password }
    ↓
AuthController.login
    ↓
AuthService.login
    ↓
authenticationManager.authenticate(
    UsernamePasswordAuthenticationToken.unauthenticated(email, password)
)
    ↓
ProviderManager
    ↓
DaoAuthenticationProvider (auto-wired)
    ├── CustomUserDetailsService.loadUserByUsername(email)
    ├── PasswordEncoder.matches(rawPassword, userDetails.getPassword())
    └── Check all four isXxx() flags
    ↓
success → authenticated Authentication
failure → throws specific AuthenticationException subclass
    ↓
AuthService returns UserResponse (MT13; MT14 adds JWT)
```

---

## `AuthenticationManager` — one method, the entry point

```java
public interface AuthenticationManager {
    Authentication authenticate(Authentication authentication) throws AuthenticationException;
}
```

Takes unauthenticated token (credentials filled, `authenticated=false`), returns authenticated token (with authorities, credentials erased), or throws.

### Expose it as a bean

```java
@Bean
public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
    return config.getAuthenticationManager();
}
```

In SB 3, this is how you get it. Spring provides a fully-wired manager because our `UserDetailsService` + `PasswordEncoder` beans are present → auto-registers `DaoAuthenticationProvider`.

---

## `UsernamePasswordAuthenticationToken.unauthenticated(email, password)`

**It's just a data holder.** By itself does nothing — doesn't check anything, doesn't call DB.

```java
UsernamePasswordAuthenticationToken.unauthenticated("ash@example.com", "mypass")
// result:
// principal     = "ash@example.com"
// credentials   = "mypass"
// authorities   = []
// authenticated = false
```

**Pass to `authenticate()`** → that's where the actual work happens.

### Why `.unauthenticated()` factory, not `new UsernamePasswordAuthenticationToken(...)`?

The 2-arg constructor was ambiguous (same shape for authenticated+unauthenticated). Deprecated. Use `unauthenticated()` or `authenticated()` factories.

---

## What `authenticate()` returns

**On success:** authenticated token with:
- `principal` = `UserDetails` (your `CustomUserDetails`)
- `authorities` = roles
- `credentials` = null (erased for security)
- `authenticated = true`

**On failure:** throws a specific `AuthenticationException` subclass:

| Exception | When |
|---|---|
| `BadCredentialsException` | Password mismatch OR user not found (due to `hideUserNotFoundExceptions=true`) |
| `DisabledException` | `isEnabled() == false` |
| `LockedException` | `isAccountNonLocked() == false` |
| `AccountExpiredException` | `isAccountNonExpired() == false` |
| `CredentialsExpiredException` | `isCredentialsNonExpired() == false` |

All extend `AuthenticationException`.

---

## The service — small and declarative

```java
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserMapper userMapper;

    @Override
    public UserResponse login(LoginRequest request) {
        Authentication auth = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password())
        );
        CustomUserDetails principal = (CustomUserDetails) auth.getPrincipal();
        return userMapper.toResponse(principal.getUser());
    }
}
```

**Two deps, four lines.** The manager does everything. Service doesn't:
- Look up the user manually (manager does via UserDetailsService).
- Check the password manually (manager does via PasswordEncoder).
- Check isEnabled manually (manager does via UserDetails flags).
- Catch any exceptions (handler translates them to HTTP).

**Why no manual code:** enumeration protection + timing equalization. The manager does a dummy BCrypt hash for unknown users to equalize response time. Hand-rolling defeats both.

---

## `SecurityContext` — DON'T touch it in login

Tutorials often show:
```java
SecurityContextHolder.getContext().setAuthentication(auth);
```

**For stateless APIs: skip this.** The next request repopulates `SecurityContext` from the JWT in the Authorization header (MT16). Setting it on login would need to persist via a session, which contradicts stateless.

---

## The login response

MT13: just returns `UserResponse`. Verifies auth flow works.

MT14 upgrades to return `{ accessToken, user }` — but keep auth plumbing proven in isolation first.

---

## `LoginRequest` — like `CreateUserRequest`, but no `@Size` on password

```java
public record LoginRequest(
    @NotBlank @Email String email,
    @NotBlank String password
) {
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";    // no password
    }
}
```

No `@Size` on password here. On login we don't care about length — only if it matches. Different validation surface than registration.

---

## `GlobalExceptionHandler` additions

Three new handlers (one specific per common case + one safety-net):

```java
@ExceptionHandler(BadCredentialsException.class)
→ 401 "Invalid email or password"           // enumeration protection — generic message

@ExceptionHandler(DisabledException.class)
→ 401 "Account not enabled yet"             // specific UX message

@ExceptionHandler(AuthenticationException.class)   // catch-all parent
→ 401 "Authentication failed"
```

**Why the catch-all:** future `LockedException`, `AccountExpiredException`, etc. shouldn't become 500s. Catch-all gives us 401 for any auth exception we haven't specifically handled.

---

## Why 200 (not 201) on login

- `POST /users` → 201 — created a resource.
- `POST /auth/login` → 200 — verified a credential. Nothing created.

---

## Interview Q&A

**Q: Walk me through what `authenticationManager.authenticate()` does.**
**A:** Takes an unauthenticated `UsernamePasswordAuthenticationToken` (principal = email, credentials = password). Delegates to `DaoAuthenticationProvider`, which calls my `UserDetailsService.loadUserByUsername()`, then `PasswordEncoder.matches()` for comparison. If `hideUserNotFoundExceptions` is true (default), unknown emails get a dummy BCrypt hash to equalize timing, then throw `BadCredentialsException`. Checks all four `isXxx()` flags on `UserDetails`. On success returns an authenticated token with authorities; on failure throws a specific `AuthenticationException` subclass that my `GlobalExceptionHandler` maps to the right HTTP response.

**Q: Why don't you touch `SecurityContextHolder` in your login flow?**
**A:** My API is stateless. Each request repopulates `SecurityContext` from the JWT in the Authorization header via my JWT filter. Setting it on login would require session persistence — which contradicts stateless. For stateless APIs, login just mints a token; the context lives for the duration of the next request only.

**Q: Why not look up the user and check the password manually?**
**A:** Three reasons. (1) Duplication — DaoAuthenticationProvider already does it. (2) Enumeration protection — the manager rethrows `UsernameNotFoundException` as `BadCredentialsException` so attackers can't distinguish by exception type. (3) Timing equalization — the manager runs a dummy BCrypt hash for unknown users so response time doesn't leak existence. Hand-rolling defeats all three.

---

## Gotchas
- Deprecated 2-arg constructor on `UsernamePasswordAuthenticationToken` — use `.unauthenticated()` factory.
- Forget to expose `AuthenticationManager` as a bean → `AuthServiceImpl` injection fails.
- `AuthController` returns 201 → semantically wrong for login (no resource created).
- Specific messages on `BadCredentialsException` like "email not found" → defeats enumeration protection. Generic only.
