# MT12 — `CustomUserDetails` + `CustomUserDetailsService`

## One-line summary
Spring Security's user lookup contract. `CustomUserDetails` wraps `UserEntity`. `CustomUserDetailsService` loads by email via `UserRepository`. Authorities built with `ROLE_` prefix. `isEnabled()` wires to the entity's enabled flag.

---

## Why these exist

Spring Security's authentication flow needs a way to:
1. Look up a user by their "username" (for us: email).
2. Get their hashed password for comparison.
3. Get their authorities (roles).

Both of these are **interfaces** Spring provides — you implement them.

```
AuthenticationManager
   ↓
DaoAuthenticationProvider (auto-wired because our UserDetailsService + PasswordEncoder beans exist)
   ↓
UserDetailsService.loadUserByUsername(email)   ← YOU implement
   ↓
UserDetails object                             ← YOU implement
   ↓
PasswordEncoder.matches(raw, hashed)
   ↓
success → authenticated Authentication token
```

---

## `UserDetails` — the user representation

```java
public interface UserDetails extends Serializable {
    Collection<? extends GrantedAuthority> getAuthorities();
    String getPassword();
    String getUsername();
    boolean isAccountNonExpired();
    boolean isAccountNonLocked();
    boolean isCredentialsNonExpired();
    boolean isEnabled();
}
```

### Our implementation — wrap, don't extend

**DON'T:** `class UserEntity implements UserDetails` → pollutes entity with security framework coupling.

**DO:** separate class that holds a reference:
```java
public class CustomUserDetails implements UserDetails {
    private final UserEntity user;

    public UserEntity getUser() { return user; }   // for @AuthenticationPrincipal in MT18

    @Override public String getPassword() { return user.getPasswordHash(); }
    @Override public String getUsername() { return user.getEmail(); }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }
    @Override public boolean isEnabled() { return user.isEnabled(); }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
}
```

---

## The four `isXxx()` flags

| Method | False means | Our wiring |
|---|---|---|
| `isAccountNonExpired()` | Past expiry date | `true` (no expiry feature) |
| `isAccountNonLocked()` | Locked after failed attempts | `true` (no lockout yet) |
| `isCredentialsNonExpired()` | Password past rotation deadline | `true` (no rotation) |
| **`isEnabled()`** | Admin-disabled | **`user.isEnabled()`** (approval flow) |

Each returning `false` triggers a specific `AuthenticationException` subclass:
- `isAccountNonExpired=false` → `AccountExpiredException`
- `isAccountNonLocked=false` → `LockedException`
- `isCredentialsNonExpired=false` → `CredentialsExpiredException`
- `isEnabled=false` → `DisabledException`

---

## The `ROLE_` prefix convention

`SimpleGrantedAuthority` holds a string. Spring Security's `hasRole("ADMIN")` auto-prepends `ROLE_` → compares to `ROLE_ADMIN`.

| If authority is... | `hasRole("ADMIN")` matches? | `hasAuthority("ADMIN")` matches? |
|---|---|---|
| `"ADMIN"` | ❌ (looks for `ROLE_ADMIN`) | ✅ |
| **`"ROLE_ADMIN"`** | **✅** | ✅ (as `hasAuthority("ROLE_ADMIN")`) |

**Use `ROLE_` prefix.** It's the convention `@PreAuthorize("hasRole('ADMIN')")` relies on.

### Why `.name()` not `.toString()`

```java
"ROLE_" + user.getRole().name()
```

- `.name()` → the identifier (`"USER"`, `"ADMIN"`). **Final, can't be overridden.**
- `.toString()` → defaults to `name()` BUT can be overridden on the enum.

If someone adds a `toString` override to `Role` returning `"User"` (localized), authority becomes `ROLE_User` → all `hasRole("USER")` checks silently fail. **Pin to `.name()`.**

---

## `CustomUserDetailsService`

```java
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        UserEntity user = userRepository.findByEmail(email)
            .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));
        return new CustomUserDetails(user);
    }
}
```

**Throws `UsernameNotFoundException`** — Spring Security's own exception, not our `ResourceNotFoundException`. The DaoAuthenticationProvider expects this type.

---

## `hideUserNotFoundExceptions` (default true)

Spring Security's `DaoAuthenticationProvider` catches `UsernameNotFoundException` and **rethrows as `BadCredentialsException`** by default (`hideUserNotFoundExceptions = true`).

**Why:** enumeration protection. Attackers can't distinguish "unknown email" from "wrong password" by exception type. Also does a dummy BCrypt hash for unknown users to equalize response timing.

Translation: our service throws `UsernameNotFoundException`, but during login flow the client sees `BadCredentialsException` → generic 401 "Invalid email or password."

---

## Why expose `getUser()`

`UserDetails` has no `getId()`. MT18's `/me` endpoint needs:
```java
@GetMapping("/me")
public UserResponse getMe(@AuthenticationPrincipal CustomUserDetails principal) {
    return userMapper.toResponse(principal.getUser());   // no DB re-query
}
```

`principal.getUser()` gives the already-loaded entity. Avoids an extra `findByEmail` call.

---

## Interview Q&A

**Q: Why wrap `UserEntity` instead of making it implement `UserDetails`?**
**A:** Separation of concerns. Entity shouldn't carry security framework coupling. `UserDetails` also extends `Serializable`, which opens a session-serialization can of worms if the entity gets loaded into session (stateless or not). Wrapping keeps the entity clean.

**Q: Why `ROLE_` prefix on authorities?**
**A:** Spring Security's `hasRole("ADMIN")` auto-prepends `ROLE_` and matches `ROLE_ADMIN`. If I stored just `"ADMIN"`, `hasRole("ADMIN")` wouldn't match it — I'd have to use `hasAuthority("ADMIN")`. The convention is `ROLE_` so `hasRole()` works out of the box.

**Q: Why does `loadUserByUsername` throw Spring's `UsernameNotFoundException` and not your `ResourceNotFoundException`?**
**A:** The `DaoAuthenticationProvider` expects this specific exception type. It catches it and (with `hideUserNotFoundExceptions=true`, default) rethrows as `BadCredentialsException` — enumeration protection. Our `ResourceNotFoundException` would bypass that mechanism, leaking "user exists / doesn't exist" information.

---

## Gotchas
- `UserEntity` has no `getRole().getName()` — enums use `.name()` or `.toString()`, not getters.
- Forget `@Service` on `CustomUserDetailsService` → not a bean → `DaoAuthenticationProvider` falls back to the in-memory default → every login fails.
- Return `null` from `loadUserByUsername` instead of throwing → undefined behavior; Spring expects the exception.
- Omit `@Transactional(readOnly = true)` → still works, but misses the pattern + performance hint.
