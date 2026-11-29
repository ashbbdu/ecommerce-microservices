# Identity-v2 MT13 — Login Endpoint (AuthService + AuthController + AuthenticationManager)

> **Covers:** identity-v2 MT13 (POST `/api/v1/auth/login` end-to-end — AuthenticationManager flow, typed exception propagation, placeholder token for MT14).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/security/{AuthService, AuthServiceImpl, AuthController, dto/*}.java`.
> **Follow-up:** MT14 (JwtService — wire real JWT into AuthServiceImpl's placeholder slot).

---

## Why this MT exists (big picture)

MT9-11 built registration flow. **MT13 builds login** — user submits credentials, server verifies via Spring Security's `AuthenticationManager`, returns token + user data.

**Why at MT13:**
- `AuthenticationManager` needs `UserDetailsService` bean (MT12 done)
- `AuthenticationManager` needs `PasswordEncoder` bean (MT9 done)
- MT14 `JwtService` will plug into login's placeholder token slot — minimal refactor
- MT28 refresh tokens add to same flow

**Scope note:** original identity has refresh + JwtService wired. MT13 strips these. Placeholder `"eyz..."` token establishes contract shape; MT14 replaces with real JWT.

---

## Core concept 1: `AuthenticationManager` — Spring Security's orchestrator

### What it does
Central Spring Security bean that authenticates users given credentials. Hides complexity: calls `UserDetailsService`, compares password via `PasswordEncoder`, checks status flags, throws typed exceptions on failure.

### Why use it (vs manual check)

**Anti-pattern:**
```java
UserEntity user = userRepository.findByEmail(email).orElseThrow(...);
if (!passwordEncoder.matches(password, user.getPasswordHash())) {
    throw new BadCredentialsException("...");
}
if (!user.isEnabled()) throw new DisabledException("...");
// ... more status checks
```

Tangles business logic with auth; inflexible for future enhancements (MFA, OAuth, custom providers).

**Our pattern:**
```java
Authentication authentication = authenticationManager.authenticate(
    UsernamePasswordAuthenticationToken.unauthenticated(email, password)
);
```

AuthenticationManager internally:
1. Calls `UserDetailsService.loadUserByUsername(email)`
2. `PasswordEncoder.matches(input, userDetails.getPassword())`
3. Checks `isEnabled()`, `isAccountNonExpired()`, `isAccountNonLocked()`, `isCredentialsNonExpired()`
4. Success → returns `Authentication` with principal + authorities
5. Failure → throws typed exception (`BadCredentialsException`, `DisabledException`, etc.)

### Interview framing
> *"`AuthenticationManager` Spring Security ka central authentication orchestrator. Internally delegates to `UserDetailsService` for user lookup + `PasswordEncoder` for password matching + status checks via `UserDetails` boolean methods. Typed exceptions (`BadCredentialsException`, `DisabledException`, `UsernameNotFoundException`) enable specific error responses in GlobalExceptionHandler (MT17). Manual password check in service = anti-pattern. AuthenticationManager extension points: custom `AuthenticationProvider` beans auto-wire into manager — plug-and-play for MFA/OAuth/LDAP future."*

---

## Core concept 2: `UsernamePasswordAuthenticationToken` — 2 lifecycle states

Spring Security's ONE Authentication class, TWO states:

1. **Unauthenticated** — just credentials, not verified
   - Created via `.unauthenticated(principal, credentials)` static factory
   - Passed TO `authenticationManager.authenticate(...)`

2. **Authenticated** — manager has verified, populated authorities
   - Returned FROM `authenticationManager.authenticate(...)`
   - Can read `getPrincipal()`, `getAuthorities()`
   - **Credentials typically cleared** post-auth (security — prevents password sitting in memory)

### Why factory method (not deprecated constructor)

Old `new UsernamePasswordAuthenticationToken(principal, credentials)` constructor existed but deprecated. Factory makes intent explicit — "this is pre-auth, send through pipeline."

---

## Core concept 3: `AuthenticationManager` bean — how to expose

Spring Security 5.7+ removed auto-exposure as bean. Must explicitly:

```java
@Bean
public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
    return config.getAuthenticationManager();
}
```

### Why `AuthenticationConfiguration` indirection

Spring Security's `AuthenticationConfiguration` auto-wires all components (UserDetailsService, PasswordEncoder, custom AuthenticationProviders) into the manager. Direct `new ProviderManager(...)` instantiation skips auto-wiring → broken manager.

**Trust the framework:** `config.getAuthenticationManager()` returns fully-configured.

### Interview framing
> *"Spring Security 5.7+ removed auto-exposure of `AuthenticationManager` — requires explicit `@Bean` declaration. `AuthenticationConfiguration` discovers all `UserDetailsService`/`PasswordEncoder`/custom `AuthenticationProvider` beans in context and composes them. Direct instantiation skips this → manager missing providers → auth fails. Convention: `config.getAuthenticationManager()` in `@Bean` method."*

---

## Core concept 4: Authentication exceptions hierarchy

```
AuthenticationException (base, extends RuntimeException)
    ↓
├── BadCredentialsException          — wrong password OR email not found (masked for security)
├── DisabledException                — account disabled (enabled=false)
├── LockedException                  — account locked
├── AccountExpiredException          — account expired
├── CredentialsExpiredException      — password expired
├── UsernameNotFoundException        — RAW "user not found" (masked by default)
```

### Account enumeration prevention

By default, `AuthenticationManager` **masks `UsernameNotFoundException` as `BadCredentialsException`** — attacker can't distinguish "wrong email" vs "wrong password." Default is secure; don't change.

### MT17 will add handlers

GlobalExceptionHandler currently has 6 handlers; MT17 will add:
- `BadCredentialsException` → 401 "Invalid email or password"
- `DisabledException` → 403 "Account pending approval"
- `AuthenticationException` safety net → 401

**For MT13 scope:** these exceptions bubble to `Exception.class` safety net → 500 (ugly). MT17 fixes.

---

## File-by-file walkthrough

### File 1: `LoginRequest`

```java
package com.commerce.identity.security.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Email is a required field")
        @Email(message = "Please enter a valid email")
        String email,

        @NotBlank(message = "Password is a required field")
        String password
) {
    // CRITICAL: password-safe toString() override (same security rationale as CreateUserRequest MT8)
    @Override
    public String toString() {
        return "LoginRequest : [" + email + "]";
    }
}
```

**Why `security/dto/request/`** (not `user/dto/request/`): login is security concern, not user management. Separate sub-package = clean bounded contexts.

**Why no `@Size(min=8)` on password:** registration validates strength; login validates "present" (user may be entering old/wrong password — don't gate on length).

**`toString()` override:** password MUST NEVER leak to logs. Record default includes all fields.

---

### File 2: `LoginResponse`

```java
package com.commerce.identity.security.dto.response;

import com.commerce.identity.user.dto.response.UserResponse;

public record LoginResponse(
        String accessToken,         // JWT — empty placeholder for MT13, populated MT14
        UserResponse user           // full profile (safe DTO, no passwordHash)
) {}
```

**Why 2 fields:**
- `accessToken` — JWT for subsequent authenticated requests
- `user` — profile upfront, prevents immediate `/me` request after login (perf)

**Why no refreshToken yet:** MT28 scope. Can add later without breaking JSON contract (clients ignore unknown fields).

**No `toString()` override:** JWT is short-lived (vs password which is forever). Trade-off: log JWT occasionally OK for debugging.

---

### File 3: `AuthService` (interface)

```java
public interface AuthService {
    LoginResponse login(LoginRequest request);
}
```

Minimal. MT28 adds `refreshToken(RefreshRequest)`.

---

### File 4: `AuthServiceImpl`

```java
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserMapper userMapper;

    @Override
    @Transactional                    // NOTE: redundant for read-only auth flow; harmless
    public LoginResponse login(LoginRequest request) {
        // 1. Build unauthenticated token with credentials
        // AuthenticationManager internally handles:
        //   - loadUserByUsername(email) via CustomUserDetailsService
        //   - BCrypt password comparison
        //   - Status checks (enabled/locked/expired)
        //   - Returns authenticated Authentication OR throws typed exception
        Authentication authentication = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password())
        );

        // 2. Extract authenticated principal (safe cast — our UserDetailsService returns CustomUserDetails)
        CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();

        // 3. TODO MT14: replace with jwtService.issueToken(user)
        String accessToken = "eyz...";

        // 4. Convert UserEntity → safe outbound DTO
        return userMapper.toLoginResponse(accessToken, user.getUser());
    }
}
```

### Why NO explicit exception handling

AuthenticationManager throws typed exceptions. We don't catch — let propagate. MT17 GlobalExceptionHandler translates:
- `BadCredentialsException` → 401
- `DisabledException` → 403
- Other `AuthenticationException` → 401

For MT13: exceptions fall to `Exception.class` safety net → 500. MT17 fixes to proper codes.

### Why cast to `CustomUserDetails`

Safe because:
- Our `CustomUserDetailsService.loadUserByUsername` returns `CustomUserDetails` concrete type
- AuthenticationManager preserves principal type
- Cast lets us call `user.getUser()` (non-standard method we added in MT12)

Without cast, principal is `Object` → can't access domain-specific `.getUser()`.

### `@Transactional` discussion

Login is effectively read-only (`CustomUserDetailsService` already has `@Transactional(readOnly=true)`). Outer `@Transactional` on login method is **redundant** but **harmless** — nests transaction in existing read-only.

**Alternatives:**
- Remove `@Transactional` from login method (cleanest)
- Use `@Transactional(readOnly = true)` for optimization signal

Original identity has `@Transactional` on login too; we match. Minor over-engineering.

---

### File 5: `AuthController`

```java
@RestController
@RequestMapping("/api/v1/auth")          // auth namespace, separate from /users
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")               // final URL: POST /api/v1/auth/login
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(response);    // 200 OK (NOT 201 — no resource created)
    }
}
```

### Why 200 OK (not 201)
- 201 = Created (POST creates resource)
- Login creates session-like state but no actual DB resource (JWT self-contained)
- 200 OK with body = "action completed, here's result"

### Why `/api/v1/auth/` base path

- Separation of concerns: auth endpoints distinct from user management
- MT28 refresh token also under `/auth/refresh` — clean grouping
- Industry pattern — Auth0, Keycloak, Firebase use dedicated `/auth/*` namespace

---

### Update: SecurityConfig — 2 changes

```java
// 1. Add AuthenticationManager bean
@Bean
public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
    return config.getAuthenticationManager();
}

// 2. Permit /api/v1/auth/** (login + future refresh)
.authorizeHttpRequests(auth -> auth
    .requestMatchers(
        "/api/v1/users/register",
        "/api/v1/auth/**",              // ← NEW
        "/actuator/health"
    ).permitAll()
    .anyRequest().authenticated()
)
```

**Why `/**` wildcard:** covers login (MT13) + future refresh (MT28). Auth endpoints inherently public.

---

### Update: UserMapper — add `toLoginResponse`

```java
public LoginResponse toLoginResponse(String accessToken, UserEntity entity) {
    return new LoginResponse(
        accessToken,
        toResponse(entity)          // reuses existing toResponse — DRY
    );
}
```

**Why in UserMapper** (not separate AuthMapper):
- Uses existing `toResponse` — would be duplication in separate class
- Small helper; one-method AuthMapper = over-abstraction
- Original identity places here too

**When to split:** if auth-specific mapping grows (refresh, logout mappers), extract to AuthMapper.

---

## End-to-end flow (what happens when POST /api/v1/auth/login hits)

```
Client sends POST /api/v1/auth/login { "email": "...", "password": "..." }
    ↓ SecurityConfig: /api/v1/auth/** permitAll → request passes security
    ↓ Jackson deserializes JSON → LoginRequest
    ↓ @Valid triggers validation (both fields @NotBlank, email @Email)
    ↓ Validation pass → AuthController.login called
    ↓ authService.login(request)
    ↓ AuthServiceImpl.login:
        ↓ Build UsernamePasswordAuthenticationToken.unauthenticated(email, password)
        ↓ authenticationManager.authenticate(token):
            ↓ CustomUserDetailsService.loadUserByUsername(email)
                ↓ userRepository.findByEmail(email)
                ↓ If not found: throw UsernameNotFoundException (masked as BadCredentials)
                ↓ Return new CustomUserDetails(user)
            ↓ PasswordEncoder.matches(input password, userDetails.getPassword() [hash])
                ↓ BCrypt comparison
                ↓ Mismatch → throw BadCredentialsException
            ↓ Check UserDetails.isEnabled/isAccountNonExpired/etc.
                ↓ Any false → throw typed exception (DisabledException/LockedException/etc.)
            ↓ All pass → return Authentication with principal = CustomUserDetails
        ↓ Cast principal to CustomUserDetails
        ↓ Generate placeholder token "eyz..." (MT14 will replace)
        ↓ userMapper.toLoginResponse(token, user.getUser())
            ↓ toResponse(entity) → UserResponse DTO
            ↓ new LoginResponse(token, userResponse)
    ↓ 200 OK + LoginResponse JSON
```

---

## Verification expectations

### Test 1: Login with correct credentials, disabled user → 500

Default registration = `enabled=false` (admin-approval pattern). Login fails with `DisabledException`. Safety net → 500. **Proves auth flow wired.** MT17 fixes to 403.

### Test 2: Login with wrong password → 500

`BadCredentialsException` → safety net → 500. MT17 fixes to 401.

### Test 3: Enable user manually → login success → 200 OK

```sql
UPDATE identity_v2.users SET enabled = true WHERE email = '...';
```

Returns:
```json
{
    "accessToken": "eyz...",
    "user": { "id": ..., "email": "...", ..., "enabled": true }
}
```

MT14 replaces placeholder with real JWT.

### Test 4: Validation failure → 400

Invalid email format OR empty password → `MethodArgumentNotValidException` → 400 with fieldErrors.

### Test 5: Register regression → 201

Existing registration still works.

---

## Done criteria (met)

- [x] 5 new files + 2 updates
- [x] AuthenticationManager flow (not manual check)
- [x] `.unauthenticated()` factory (not deprecated constructor)
- [x] Cast to CustomUserDetails
- [x] Placeholder accessToken (MT14 wiring point)
- [x] SecurityConfig: AuthenticationManager bean + `/api/v1/auth/**` permit
- [x] UserMapper: `toLoginResponse` method
- [x] 200 OK on login (not 201)
- [x] Password-safe `toString()` on LoginRequest

---

## Carry-forward nits (fix anytime)

1. Unused `LoginRequest` import in UserMapper
2. `@Transactional` redundant on login method (effectively read-only)
3. Variable naming `UserEntity response` → should be `user` or `entity`

---

## Common pitfalls (interview + personal)

### Pitfall 1: Manual password check in service
`findByEmail().orElseThrow + passwordEncoder.matches` = tangles business logic with auth. Let AuthenticationManager handle.

### Pitfall 2: Deprecated constructor
`new UsernamePasswordAuthenticationToken(email, password)` deprecated. Use `.unauthenticated(...)` factory.

### Pitfall 3: Missing AuthenticationManager bean
`NoSuchBeanDefinitionException` at boot. Must explicitly expose since Spring Security 5.7+.

### Pitfall 4: Catching AuthenticationException in service
Breaks typed-exception propagation. Let bubble to GlobalExceptionHandler (MT17 adds specific handlers).

### Pitfall 5: Returning 201 for login
Wrong REST semantic. Login = action completion, not resource creation. 200 OK.

### Pitfall 6: Missing `/api/v1/auth/**` in permitAll
Login returns 401. All auth endpoints must be public.

### Pitfall 7: Password in LoginRequest.toString()
Default record toString leaks password to logs. Always override.

### Pitfall 8: Not casting getPrincipal()
Returns Object — can't access CustomUserDetails-specific methods like `.getUser()`.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT13 (Login endpoint)
- Files built: `security/dto/request/LoginRequest.java`, `security/dto/response/LoginResponse.java`, `security/AuthService.java`, `security/AuthServiceImpl.java`, `security/AuthController.java`
- Files modified: `security/SecurityConfig.java`, `user/UserMapper.java`
- Related MASTER_PLAN entry: Phase 2, MT13 ✅
- Reference: original identity `security/Auth*.java` + `security/dto/*`
