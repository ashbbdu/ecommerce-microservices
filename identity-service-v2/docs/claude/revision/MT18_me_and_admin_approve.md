# MT18 — `/me` + Admin approve endpoint

> **Status:** ✅ Complete (2026-12-03) — note: order flipped from original plan (MT18 before MT17 to surface default-handler ugliness as motivation for MT17)

## Scope

Added first real business endpoints that exercise authentication + authorization:
- `GET /api/v1/auth/me` — returns current user info (any authenticated)
- `PATCH /api/v1/users/{id}/approve` — admin-only; sets `enabled=true` on target user

## Why this MT exists

Identity was "write-only" (register/login only). No way to:
- Prove auth works end-to-end (no 2xx-returning protected endpoint)
- Approve users (admin workflow broken; new users default `enabled=false`)
- Test MT17 handlers visibly (no endpoint triggers 401/403 failures meaningfully)

## Key concepts introduced

### 1. `@EnableMethodSecurity` — **CRITICAL silent-bug trap**
`@PreAuthorize` requires this annotation on config to activate. Without it: **annotation silently ignored**, any authenticated user hits admin endpoints. Caught in review — user initially forgot this, approve endpoint was callable by ROLE_USER. Interview staple: top Spring Security misconfiguration.

- Old (Spring Security 5.x): `@EnableGlobalMethodSecurity(prePostEnabled = true)`
- New (Spring Security 6+): `@EnableMethodSecurity` (prePostEnabled defaults true)

### 2. `@AuthenticationPrincipal CustomUserDetails principal`
Direct connection to MT16k. Spring reads `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`, casts to our type, injects. Why `CustomUserDetails` (concrete) not `UserDetails` (interface) in controllers: we need `principal.getUser()` → access `UserEntity`. Controllers are business boundary; pragmatic to use concrete type. (Contrast: MT16 filter used `UserDetails` interface for DIP — infrastructure layer, different concern.)

### 3. `@PreAuthorize("hasRole('ADMIN')")`
- `hasRole('ADMIN')` strips `ROLE_` prefix implicitly → matches our `"ROLE_" + role.name()` from MT12 `CustomUserDetails.getAuthorities()`
- `hasAuthority('ADMIN')` would NOT match (exact string)
- `hasRole('ROLE_ADMIN')` would NOT match (double-prefix bug)
- SpEL supports advanced: `hasRole('ADMIN') or #id == principal.user.id`

### 4. `getAuthorities()` called multiple times per request
Discovered via debug println: method invoked at least twice per request (MT16k filter + downstream readers). After `@EnableMethodSecurity`: 3+ calls (AuthorizationManager + @PreAuthorize SpEL evaluator added). Implementation must return stable/immutable/cheap data. Never do DB fetch here. Our `List.of(SimpleGrantedAuthority(...))` is correct — immutable, O(1), safe.

### 5. PATCH vs PUT for status flip
PATCH = partial update (one field: `enabled`). PUT = full replacement (would need entire user DTO). PATCH chosen for approve endpoint — REST idiom.

### 6. Admin bootstrap
Chicken-and-egg: no admin via API (register creates ROLE_USER). Options: Flyway seed migration (production-correct) vs manual DB UPDATE (prototype). Chose UPDATE for speed.

## File changes

- `SecurityConfig.java` — added `@EnableMethodSecurity` + import
- `CustomUserDetails.java` — removed debug println (line 23 earlier)
- `UserService.java` — added `UserResponse approve(Long id)` method signature
- `UserServiceImpl.java` — implemented `approve` with `@Transactional`, findById + `ResourceNotFoundException`, `setEnabled(true)`, mapper.toResponse
- `AuthController.java` — added `GET /me` with `@AuthenticationPrincipal CustomUserDetails`
- `AuthService.java` + `AuthServiceImpl.java` — added `me(CustomUserDetails)` method
- `UserController.java` — added `PATCH /{id}/approve` with `@PreAuthorize("hasRole('ADMIN')")`

## Design choices

### `/me` placed under `/auth` not `/users`
Industry split ~50/50. User chose `/auth/me` — session-scoped ("current session's identity"). Valid. Side effect: falls under `/api/v1/auth/**` permitAll in SecurityConfig → without token, principal is null → NPE risk. Accepted as tech debt for now; will revisit in Phase 7 integration cleanup.

### Why `@PreAuthorize` on controller not service
Authorization = presentation concern. Service layer stays reusable for other internal flows. Clean separation. Industry split exists; controller placement preferred for simple cases.

## Bugs caught in review

### Bug 1 — Silent security hole
User forgot `@EnableMethodSecurity`. `@PreAuthorize` was silently ignored → any authenticated user approved users. Classic trap. Fixed by adding annotation.

### Bug 2 — Debug println in getAuthorities
Caused "USER user roles" to print twice (not a bug — getAuthorities is called multiple times per request by various Spring components). Removed println; explained the multi-call behavior.

## Testing performed

1. `/me` with valid token → 200 + user JSON (first successful end-to-end auth request 🎉)
2. `/approve` as USER → 403 empty body (confirms `@EnableMethodSecurity` works; ugly default — MT17 target)
3. `/approve` as ADMIN → 200 + updated UserResponse with enabled=true

## Interview framing

> *"MT18 proves the authentication system works end-to-end. `@AuthenticationPrincipal` demonstrates the direct connection between filter (MT16k set the Authentication) and controller (Spring injects the principal from SecurityContext). Hit the classic `@EnableMethodSecurity` trap during implementation — `@PreAuthorize` requires this annotation; without it, silently ignored, any authenticated user can hit admin endpoints. Top-cited Spring Security misconfiguration — I'd recommend a CI check or annotation processor to detect missing @EnableMethodSecurity when @PreAuthorize is present. Also observed that `UserDetails.getAuthorities()` is called multiple times per request by various Spring components (filter, AuthorizationManager, @PreAuthorize SpEL evaluator), reinforcing that the implementation must be immutable/cheap. Design choice: `/me` under `/auth` for session semantics (vs `/users/me` resource semantics) — both valid."*

## Pending cleanup (deferred)

- Split `/api/v1/auth/**` permitAll into specific `/auth/login` only, so `/auth/me` falls under `.anyRequest().authenticated()`
- AuthController's `/me` method named `login(...)` — copy-paste leftover; rename to `me(...)`
- UserController: unused `HttpStatus` import
- Flyway V2 admin seed migration (vs manual DB UPDATE)

## Next
- **MT17** — CustomAuthenticationEntryPoint + CustomAccessDeniedHandler → converts the ugly 403 empty bodies into proper JSON matching ErrorResponse shape
