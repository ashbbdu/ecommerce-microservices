# MT18 — `GET /me` + admin-only approve endpoint

## One-line summary
First endpoints that actually use the SecurityContext populated by our filter. `GET /me` uses `@AuthenticationPrincipal` (no DB query). `PUT /{id}/approve` uses `@PreAuthorize("hasRole('ADMIN')")` for role-based access.

---

## What's new in this MT

- **`@EnableMethodSecurity`** on `SecurityConfig` → activates `@PreAuthorize` annotations.
- **`@AuthenticationPrincipal`** in `getMe` → injects authenticated user from SecurityContext.
- **`@PreAuthorize("hasRole('ADMIN')")`** on approve → role check at method entry.
- **`setEnabled(boolean)` setter** on `UserEntity` → first mutable field exposed for admin workflow.
- **`AccessDeniedException` handler** in `GlobalExceptionHandler` → clean 403 JSON when `@PreAuthorize` denies.

---

## `@AuthenticationPrincipal` — the magic injection

```java
@GetMapping("/me")
public ResponseEntity<UserResponse> getMe(@AuthenticationPrincipal CustomUserDetails principal) {
    return ResponseEntity.ok(userService.getMe(principal));
}
```

**The client sends only a token.** They never send a "principal" object.

**How Spring fills `principal`:**
1. Our filter (MT16k) populated `SecurityContextHolder` with the authenticated `CustomUserDetails`.
2. Spring sees `@AuthenticationPrincipal` on a method parameter.
3. Spring's argument resolver reads `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`.
4. Injects it into the method parameter.

**Why not inject it in the controller when a request can't get an authenticated user?** The method only runs if auth succeeded. If the request has no token (or a bad one), the filter + security chain reject BEFORE the method is called. By the time `getMe` runs, `principal` is guaranteed non-null.

**No DB query in getMe:** `principal.getUser()` returns the `UserEntity` our filter loaded earlier in this same request. Fresh for the current call.

---

## `@PreAuthorize("hasRole('ADMIN')")` — method security

```java
@PreAuthorize("hasRole('ADMIN')")
@PutMapping("/{id}/approve")
public ResponseEntity<UserResponse> approveUser(@PathVariable Long id) { ... }
```

**How it works:**
- Spring Security wraps the method in an AOP proxy at startup.
- When a request hits the method, the proxy intercepts BEFORE the method body runs.
- Proxy evaluates the SpEL expression `hasRole('ADMIN')` against the current `SecurityContext`.
- If user has `ROLE_ADMIN` authority → method runs.
- If NOT → proxy throws `AccessDeniedException` → caught by `GlobalExceptionHandler` → 403 clean JSON.

**Critical requirement — `@EnableMethodSecurity` on SecurityConfig:**

Without this annotation, Spring **does not scan** for `@PreAuthorize`. The annotation becomes a comment, the method runs for anyone. **Silent authorization bypass.** Classic bug.

```java
@Configuration
@EnableWebSecurity
@EnableMethodSecurity   // ← REQUIRED for @PreAuthorize to activate
@RequiredArgsConstructor
public class SecurityConfig { ... }
```

---

## `hasRole('ADMIN')` vs `hasAuthority('ROLE_ADMIN')`

Both work. Difference:
- **`hasRole('ADMIN')`** → Spring auto-prepends `ROLE_` → compares to `ROLE_ADMIN`.
- **`hasAuthority('ROLE_ADMIN')`** → literal string compare, no prepending.

**Our authorities are stored as `ROLE_USER` / `ROLE_ADMIN`** (from `CustomUserDetails.getAuthorities()`). Both expressions match. **Convention: `hasRole()`.**

If you ever use authorities WITHOUT the `ROLE_` prefix (e.g., permissions like `READ_USERS`, `DELETE_PRODUCTS`), use `hasAuthority('READ_USERS')` — don't force the role convention onto permission-style authorities.

---

## The AccessDeniedException wiring

Two paths produce `AccessDeniedException`:
1. **`requestMatchers().hasRole()` in SecurityConfig** → thrown by `AuthorizationFilter` → caught by `ExceptionTranslationFilter` → delegates to our `CustomAccessDeniedHandler`.
2. **`@PreAuthorize` on a method** → thrown by AOP proxy inside DispatcherServlet → caught by `GlobalExceptionHandler.@ExceptionHandler(AccessDeniedException.class)`.

**Both produce the same JSON response shape** because both ultimately use the writer / same error format.

**The bug we hit:** without `@ExceptionHandler(AccessDeniedException.class)` in `GlobalExceptionHandler`, path (2) falls to the catch-all `Exception` handler → **500** instead of 403. Classic.

**The IDE auto-import trap:** `AccessDeniedException` has TWO classes with the same name:
- `java.nio.file.AccessDeniedException` (file system)
- `org.springframework.security.access.AccessDeniedException` (Spring Security — what we want)

Auto-importing the wrong one silently breaks the handler.

---

## `setEnabled` — first targeted setter on `UserEntity`

```java
@Setter
@Column(name = "enabled", nullable = false)
private boolean enabled;
```

Field-level `@Setter` generates ONLY `setEnabled`, not setters for every field. Keeps the entity mostly immutable except for this one admin-mutable field.

**Why not blanket `@Setter` on the class?** We discussed in MT6 — exposes `setId`, `setEmail`, `setPasswordHash`, `setRole` — footguns. Target mutation to the fields that actually need it.

---

## Approve relies on Hibernate dirty-check (no explicit `save`)

```java
@Override
public UserResponse approveUser(Long id) {
    UserEntity user = userRepository.findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));
    user.setEnabled(true);
    return userMapper.toResponse(user);
    // NO userRepository.save(user) call
}
```

**How this persists without `save`:**
1. Method is inside `@Transactional`.
2. `findById` returns a **managed entity** — Hibernate tracks it.
3. `setEnabled(true)` modifies the managed entity's field.
4. At method return, `@Transactional` commits the transaction.
5. Hibernate's dirty-check sees `enabled` changed, auto-generates `UPDATE users SET enabled = true WHERE id = ?`.
6. SQL executes before commit.

**Why not call `save` explicitly?** `save` is for detached entities (loaded in a different session, or manually constructed). For managed entities, `save` is a no-op (same instance returned). Explicit `save` here would be clutter.

**Interview trap:** if the method weren't `@Transactional`, Hibernate's session would close before dirty-check runs → changes lost silently. Our class-level `@Transactional` saves us.

---

## Interview Q&A

**Q: Walk me through how `@AuthenticationPrincipal` fills your `principal` parameter.**
**A:** The client sends only a JWT in the Authorization header. My filter parses it, loads the user from DB via `UserDetailsService`, and sets the resulting `CustomUserDetails` in `SecurityContextHolder` for this request's thread. When Spring calls my controller method, its argument resolver sees `@AuthenticationPrincipal`, reads `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`, and binds it to the parameter. Zero DB query at the controller — the principal was loaded earlier in the pipeline.

**Q: What activates `@PreAuthorize`?**
**A:** `@EnableMethodSecurity` on my `SecurityConfig`. Without it, `@PreAuthorize` is inert — the annotation is scanned but doesn't produce the AOP proxy that enforces the SpEL expression. Method runs for anyone. Classic silent-bypass bug.

**Q: How does your admin approve persist without calling `save`?**
**A:** Hibernate's dirty check. The method is `@Transactional`. `findById` returns a managed entity Hibernate tracks. When I call `setEnabled(true)`, the managed entity's state changes. At transaction commit (method return), Hibernate compares current state to the snapshot it took at load, sees the diff, auto-generates the UPDATE. Explicit `save` is for detached entities, not managed ones.

**Q: Why do you need an `AccessDeniedException` handler in `GlobalExceptionHandler` when you already have `CustomAccessDeniedHandler`?**
**A:** Two different paths produce `AccessDeniedException`. The filter-chain version (from `requestMatchers().hasRole()`) is caught by `ExceptionTranslationFilter` → delegates to `CustomAccessDeniedHandler`. The method-security version (from `@PreAuthorize`) is thrown by AOP proxy inside DispatcherServlet and bubbles up to `@RestControllerAdvice` — the handler. Without the handler, the AOP-thrown version falls to my catch-all `Exception` handler and becomes a 500 instead of 403.

---

## Gotchas
- **Forgot `@EnableMethodSecurity`** → `@PreAuthorize` doesn't activate → silent authorization bypass. Not a compile error, not a warning — just works for everyone.
- **IDE auto-imports wrong `AccessDeniedException`** → `java.nio.file.AccessDeniedException` instead of Spring's. Handler never fires → 500 responses.
- **`hasRole('ROLE_ADMIN')`** instead of `hasRole('ADMIN')` → Spring auto-prepends ROLE_ twice → compares to `ROLE_ROLE_ADMIN` → never matches.
- **Entity-level `@Setter`** instead of field-level → exposes `setId`, `setPasswordHash`, etc. Pick target fields only.
- **Missing `@Transactional` on `approve`** → dirty check doesn't fire at commit → changes silently lost. Class-level `@Transactional` saves us here.
- **Explicit `save` call on managed entity** — not wrong, just unnecessary noise.

---

## The full gated endpoint

```java
@GetMapping("/me")
public ResponseEntity<UserResponse> getMe(@AuthenticationPrincipal CustomUserDetails principal) {
    return ResponseEntity.ok(userService.getMe(principal));
}

@PreAuthorize("hasRole('ADMIN')")
@PutMapping("/{id}/approve")
public ResponseEntity<UserResponse> approveUser(@PathVariable Long id) {
    return ResponseEntity.ok(userService.approveUser(id));
}
```

Two endpoints. Full JWT + role gate. First time all our authentication + authorization machinery is actually exercised end-to-end.

---

## Related
- MT12 — `CustomUserDetails` + `getUser()` exposed, used here via `@AuthenticationPrincipal`.
- MT16k — populates `SecurityContext`, which `@AuthenticationPrincipal` reads from.
- MT17 — `CustomAccessDeniedHandler` handles `AuthorizationFilter`-triggered 403s; MT18's `GlobalExceptionHandler.handleAccessDenied` handles `@PreAuthorize`-triggered 403s. Different code paths, same JSON shape.
- MT9 — Hibernate dirty-check mechanics discussed under `@Transactional`.
