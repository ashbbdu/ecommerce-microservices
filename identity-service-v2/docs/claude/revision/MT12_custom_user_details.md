# Identity-v2 MT12 — CustomUserDetails + CustomUserDetailsService

> **Covers:** identity-v2 MT12 (Spring Security adapter — `UserDetails` + `UserDetailsService` implementation).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/security/{CustomUserDetails, CustomUserDetailsService}.java`.
> **Follow-up:** MT13 (AuthService + AuthController login — uses `AuthenticationManager` which depends on `UserDetailsService`).

---

## Why this MT exists (big picture)

MT11 enabled SecurityConfig with permit for register. Lekin login flow (MT13) ke liye Spring Security ko **DB se user kaise fetch karna** aur **uske fields kaise samajhna** — yeh batana zaroori hai.

- Spring Security hamari `UserEntity` ki koi knowledge nahi rakhta
- Spring Security sirf `UserDetails` interface samajhta
- **Adapter banana hai** — `UserEntity` → `UserDetails` conversion

**2 files:**
1. `CustomUserDetails implements UserDetails` — adapter wrapping `UserEntity`
2. `CustomUserDetailsService implements UserDetailsService` — loader by email

**Bonus side effect:** `Using generated security password: ...` log GONE after this MT.

---

## Dependency chain — MT12 kyun ab

```
MT13 login endpoint
    ↓ needs
AuthenticationManager (Spring Security orchestrator)
    ↓ needs
UserDetailsService (user lookup)
    ↓ returns
UserDetails (standard Spring Security shape)
```

MT13 ke liye MT12 prerequisite hai. MT14 JWT filter bhi `UserDetailsService` use karega user lookup ke liye token verify karne ke baad.

---

## Concept 1: Adapter pattern kyun

### Anti-pattern (don't do)

```java
@Entity
public class UserEntity implements UserDetails { }    // ❌ mixes concerns
```

Problems:
- **Concerns mix** — entity = persistence; UserDetails = security — don't couple
- **JPA proxies** — entities get Hibernate-wrapped at runtime; security methods may trigger lazy loads
- **Testability** — mocking UserDetails harder when it's entity
- **API pollution** — `getPassword()`, `isAccountNonExpired()` clutter entity

### Our pattern (correct)

```java
public class CustomUserDetails implements UserDetails {
    private final UserEntity user;    // wraps entity
    // Spring Security methods adapt entity fields
}
```

Separate class = one responsibility each. Clean separation.

### Interview framing
> *"Spring Security ka `UserDetails` interface standardize karta user representation across different backends (JDBC, LDAP, OAuth2, custom entities). Entity directly `UserDetails` implement karna anti-pattern — persistence + security concerns mix hote, JPA proxies lazy-load bugs create karte security path mein, testability compromised. Adapter pattern (`CustomUserDetails wraps UserEntity`) cleaner — separation of concerns + testable security layer independent of persistence."*

---

## Concept 2: UserDetails interface — 7 methods

### `getUsername()` — login identifier
```java
@Override public String getUsername() { return user.getEmail(); }
```
"Username" literal nahi — hamari app mein email login identifier hai, toh email return karte hain.

### `getPassword()` — hashed password
```java
@Override public String getPassword() { return user.getPasswordHash(); }
```
**NEVER plain password.** Spring Security BCrypt-compares this with login input.

### `getAuthorities()` — roles + permissions
```java
@Override
public Collection<? extends GrantedAuthority> getAuthorities() {
    if (user.getRole() == null) return List.of();
    return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
}
```

### CRITICAL: `"ROLE_"` prefix convention

Spring Security:
- **Roles** — coarse, prefixed `ROLE_` (`ROLE_ADMIN`, `ROLE_USER`)
- **Permissions** — fine-grained, no prefix (`READ_PRODUCT`, `WRITE_ORDER`)

`@PreAuthorize("hasRole('ADMIN')")` internally checks `"ROLE_ADMIN"` (prefix auto-added). If authority stored as just `"ADMIN"`, `hasRole` **silently fails** → 403 Forbidden.

**Interview framing:**
> *"Spring Security's role vs authority distinction: roles coarse groupings prefixed `ROLE_` (`ROLE_ADMIN`, `ROLE_USER`); authorities fine-grained permissions with no prefix. `hasRole('ADMIN')` checks for `ROLE_ADMIN` (prefix auto-added by Spring); `hasAuthority('ADMIN')` checks literal `ADMIN`. Convention: store with `ROLE_` prefix in authority list; use `hasRole(...)` without prefix in `@PreAuthorize`. Mismatch = silent 403 Forbidden — classic debugging rabbit hole."*

### `SimpleGrantedAuthority` — simplest impl

Just wraps a string. Spring Security only cares about `authority.getAuthority()` string.

### `isAccountNonExpired()`, `isAccountNonLocked()`, `isCredentialsNonExpired()` — all `true`

```java
@Override public boolean isAccountNonExpired() { return true; }
@Override public boolean isAccountNonLocked() { return true; }
@Override public boolean isCredentialsNonExpired() { return true; }
```

**Why all `true`:** advanced features we don't support yet:
- Account expiry (auto-expire after 1 year inactivity)
- Account lockout (after 5 failed login attempts)
- Credentials expiry (password must change every 90 days)

Not implementing → always `true` (feature disabled). If any return `false`, Spring Security rejects login with specific exception.

**Future enhancement:** add `accountExpiresAt`, `lockedAt`, `passwordChangedAt` columns + logic in these methods. Carry-forward item.

### `isEnabled()` — admin-approval status
```java
@Override public boolean isEnabled() { return user.isEnabled(); }
```

Admin-approval flow integrated:
- Fresh registrations: `enabled=false` (per MT4 schema `DEFAULT FALSE`)
- Login attempt → Spring Security sees `isEnabled() == false` → throws `DisabledException`
- GlobalExceptionHandler (MT17) catches → 403 with clean message ("Account pending approval")

---

## Concept 3: `getUser()` method (non-standard, hamara addition)

```java
public UserEntity getUser() { return user; }
```

**UserDetails interface mein yeh method nahi hai.** Humne add kiya kyunki MT18 `/me` endpoint ko full user profile chahiye hogi (firstName, lastName, etc. — not just email+roles).

Alternative: `principal.getUsername()` + repository lookup again = extra DB query, wasteful.

**Keeping `UserEntity` reference** = zero extra query for profile data.

---

## Concept 4: UserDetailsService — load by username

Spring Security contract:
```java
public interface UserDetailsService {
    UserDetails loadUserByUsername(String username) throws UsernameNotFoundException;
}
```

Spring Security iss method ko call karta authentication time pe.

### Flow (MT13 login)
```
POST /auth/login { email, password }
    ↓
AuthenticationManager.authenticate(email, password)
    ↓
UserDetailsService.loadUserByUsername(email)       ← yeh method
    ↓
Returns UserDetails
    ↓
AuthenticationManager password compare karta PasswordEncoder.matches(input, userDetails.getPassword())
    ↓
Match → authenticated → JWT generate (MT14)
```

### Why `UsernameNotFoundException` (NOT `ResourceNotFoundException`) — CRITICAL

Spring Security specifically expects `UsernameNotFoundException`. Throwing different exception type (like our domain `ResourceNotFoundException`):
- `AuthenticationManager` ko expected type nahi mila → gracefully handle nahi karta
- Bubble up unpredictable — may fall to GlobalExceptionHandler → 404 Not Found
- **Email enumeration attack vulnerability** ← CRITICAL security issue

### Email enumeration attack explained

**Best practice:** login failure response **identical** whether email not found OR password wrong:
```
401 Unauthorized: "Invalid email or password"   ← generic
```

Returning different status (404 for "email not found" vs 401 for "wrong password") **leaks user existence**:

```
Attacker POST /login { email: "victim@company.com", password: "random" }
→ 401 "Invalid password" response → email EXISTS ✅

Attacker POST /login { email: "notuser@company.com", password: "random" }
→ 404 "User not found" response → email DOESN'T exist ❌
```

Attackers enumerate valid emails → targeted phishing, credential stuffing, password spraying.

**OWASP A07:2021 — Identification and Authentication Failures** explicitly lists account enumeration.

**Fix:** throw `UsernameNotFoundException` → Spring Security wraps as generic `AuthenticationException` → always 401 "Bad credentials" regardless of root cause.

### Interview framing
> *"`UserDetailsService.loadUserByUsername` contract mandates `UsernameNotFoundException` — Spring Security's `AuthenticationManager` specifically catches this and wraps in `AuthenticationException` for generic 401 response. Throwing custom `ResourceNotFoundException` breaks contract: Spring Security doesn't catch gracefully, may leak user-existence information via different HTTP status codes (404 vs 401), enabling email enumeration attacks. OWASP A07:2021 lists account enumeration as authentication failure risk. Best practice: login failures ALWAYS generic 401 'Invalid email or password' regardless of root cause — email not found + wrong password indistinguishable to attackers."*

### Why `@Transactional(readOnly = true)`

- Method reads user — read-only transaction
- Hibernate skips dirty check (performance)
- Future with DB clustering: routes to read replica
- Defensive for future lazy loading (relationships don't exist yet)

---

## Concept 5: Side effect — "Generated password" log GOES AWAY

### Pre-MT12
```
Using generated security password: 8f7e6d5c-1234-...
```

### Why it existed
Spring Boot's `UserDetailsServiceAutoConfiguration`:
```java
@ConditionalOnMissingBean({AuthenticationManager.class, UserDetailsService.class, ...})
public InMemoryUserDetailsManager inMemoryUserDetailsManager() {
    // creates default user with random password
}
```

**Trigger:** no `UserDetailsService` bean → auto-config creates default.

### Post-MT12
We define `CustomUserDetailsService implements UserDetailsService` + `@Service` → bean registered.
`@ConditionalOnMissingBean(UserDetailsService.class)` now FALSE → auto-config skips → no default user → no log.

**Verified:** boot log clean after MT12. ✅

---

## File 1: `CustomUserDetails.java`

```java
package com.commerce.identity.security;

import com.commerce.identity.user.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

@RequiredArgsConstructor
public class CustomUserDetails implements UserDetails {

    private final UserEntity user;

    public UserEntity getUser() {
        return user;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (user.getRole() == null) return List.of();
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    @Override
    public String getPassword() { return user.getPasswordHash(); }

    @Override
    public String getUsername() { return user.getEmail(); }

    @Override
    public boolean isAccountNonExpired() { return true; }

    @Override
    public boolean isAccountNonLocked() { return true; }

    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() { return user.isEnabled(); }
}
```

### Why NOT `@Component`
Per-login instance (new `CustomUserDetails` created each `loadUserByUsername` call). Not a singleton bean. `@Component` would confuse Spring's lifecycle.

---

## File 2: `CustomUserDetailsService.java`

```java
package com.commerce.identity.security;

import com.commerce.identity.user.UserEntity;
import com.commerce.identity.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserEntity user = userRepository.findByEmail(username)
            .orElseThrow(() -> new UsernameNotFoundException(
                "User with username : " + username + " not found !"
            ));

        return new CustomUserDetails(user);
    }
}
```

### Line-by-line "why"

- `@Service` — business layer stereotype (singleton bean)
- `@RequiredArgsConstructor` — constructor injection for `final UserRepository`
- `@Transactional(readOnly = true)` — read-only transaction optimization
- `findByEmail(username)` — MT7's `Optional<UserEntity> findByEmail(String)`
- `UsernameNotFoundException` thrown — Spring Security contract + prevents email enumeration
- `return new CustomUserDetails(user)` — adapter wrapping

---

## Verification results

- Boot log: `Using generated security password` GONE ✅
- Register endpoint still returns 201 ✅ (no regression)
- MT13 unblocked (can now build AuthService using AuthenticationManager)

---

## What's NOT in MT12 (deliberate — future)

- **`AuthenticationManager` bean** — MT13 (for login endpoint)
- **Account expiry / lockout / password-rotation logic** — future hardening (hardcoded `true` for now)
- **`@CreatedBy` / `@LastModifiedBy` audit integration** — would use `AuditorAware<String>` reading from `CustomUserDetails.getUsername()`; future
- **Social login (OAuth2) UserDetailsService variants** — MT gap-plug future

---

## Common pitfalls (interview + personal)

### Pitfall 1: Missing `"ROLE_"` prefix
`@PreAuthorize("hasRole('ADMIN')")` silently fails → 403 Forbidden, debugging rabbit hole.

### Pitfall 2: Entity implementing `UserDetails` directly
Concerns coupling, JPA proxies cause lazy-load bugs, testability compromised.

### Pitfall 3: Throwing non-`UsernameNotFoundException` from `loadUserByUsername`
Spring Security doesn't catch gracefully → unpredictable response → email enumeration vulnerability.

### Pitfall 4: `@Component` on `CustomUserDetails`
Per-login instance ≠ singleton. Confuses Spring's lifecycle expectations.

### Pitfall 5: Hardcoding `return false` for one of the booleans accidentally
Entire auth flow breaks — all logins rejected without clear reason.

### Pitfall 6: Returning `UserEntity` directly as `UserDetails`
Direct entity return = no isolation between security + persistence layers.

### Pitfall 7: Forgetting `@Transactional(readOnly = true)`
Works functionally, but wastes DB resources (dirty check runs unnecessarily).

### Pitfall 8: Not exposing `getUser()`
Later MTs need full user profile — forced extra DB query via repository lookup.

---

## Done criteria (met)

- [x] `CustomUserDetails implements UserDetails` with all 7 methods
- [x] `"ROLE_"` prefix in authorities
- [x] `getUser()` exposed for MT18
- [x] `isEnabled()` maps to entity
- [x] `CustomUserDetailsService implements UserDetailsService`
- [x] `@Service` + `@RequiredArgsConstructor` + `@Transactional(readOnly = true)`
- [x] `UsernameNotFoundException` thrown (prevents email enumeration)
- [x] `Using generated security password` log gone ✅
- [x] Register endpoint still works (no regression)

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT12 (CustomUserDetails + CustomUserDetailsService)
- Files built: `src/main/java/com/commerce/identity/security/{CustomUserDetails, CustomUserDetailsService}.java`
- Related MASTER_PLAN entry: Phase 2, MT12 ✅
- Reference: original identity `security/CustomUserDetails.java` + `security/CustomUserDetailsService.java`
