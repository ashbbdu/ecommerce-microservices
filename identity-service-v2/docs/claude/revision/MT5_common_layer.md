# Identity-v2 MT5 — common/ Layer (exceptions + DTOs + GlobalExceptionHandler)

> **Covers:** identity-v2 MT5 (exception hierarchy, response DTOs, centralized exception handling).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/common/` — original identity structure mirrored exactly. Phase 1 scope = 6 basic handlers; security handlers come MT17-18.
> **Follow-up:** MT6 (UserEntity — Phase 2 begins).

---

## Why this MT exists

Phase 2 (UserService, UserController, AuthService) starts assuming **infrastructure ready**:
- Services throw domain exceptions (`UserService.register` throws `ResourceAlreadyExistsException` on duplicate email)
- Controllers return structured responses (`ResponseEntity<ErrorResponse>`)
- Exception handling centralized (not try-catch per controller method)

Without MT5:
- Exceptions reach controller → fall through to default 500
- Response shapes inconsistent across controllers
- 200+ try-catches needed across all MT6-MT18 controllers

**Three layers delivered together (atomic unit):**
1. **Exceptions** — domain-error signaling
2. **DTOs** — consistent client response shapes
3. **Advice** — exception → response conversion glue

---

## `spring-boot-starter-validation` dep required

### Why needed at MT5

Spring Boot 2.3+ removed validation from web starter (opt-in now). Without this:
- `@Valid` annotation silent no-op
- `jakarta.validation.constraints.*` imports compile fail
- `ConstraintViolationException` class not found

MT5 GlobalExceptionHandler imports `ConstraintViolation` + `ConstraintViolationException` — dep must be present to compile.

### Why not earlier (MT3)

MT3 added JPA deps only — minimal footprint principle. Validation needed when:
- DTOs (MT8 catalog, MT8 identity) use `@NotBlank`/`@Size` annotations
- Controllers (MT10 catalog, MT10 identity) use `@Valid @RequestBody`
- GlobalExceptionHandler (MT5) needs to catch validation failures

MT5 is the earliest MT that actually needs it → add here.

---

## Exception hierarchy — "exception as semantic signal"

### Problem with generic `RuntimeException`

```java
throw new RuntimeException("User not found: " + id);
```

- Framework can't distinguish "404 scenario" from "500 scenario"
- Type-safe handler mapping impossible
- IDE refactor-unfriendly

### Solution: typed hierarchy

```
java.lang.RuntimeException (JDK)
    ↓
BusinessException (abstract)      ← domain errors ka marker
    ↓
├── ResourceNotFoundException            → 404
├── ResourceAlreadyExistsException       → 409
├── (future) InvalidOperationException   → 400
└── (future) UnauthorizedActionException → 403
```

### Why abstract `BusinessException`

```java
public abstract class BusinessException extends RuntimeException { ... }
```

Two purposes:
1. **Prevent direct throw** — `throw new BusinessException(...)` compile error; forces specific subclass
2. **Cross-cutting pivot** — `@ExceptionHandler(BusinessException.class)` can catch all domain errors for metrics/logging

### Why `RuntimeException` (unchecked) over `Exception` (checked)

| | Checked (`extends Exception`) | Unchecked (`extends RuntimeException`) |
|---|---|---|
| Caller chain | Must declare `throws` everywhere | Clean signatures |
| Framework integration | Clunky | Spring/Hibernate convention |
| Business error signal | Overkill | Right fit |

**Rule:** domain errors unchecked; infrastructure exceptions (I/O, DB) may be checked but wrapped before bubbling.

---

## DTOs as records

### `ErrorResponse` design (6 fields)

```
timestamp | status | error | message | path | fieldErrors
```

**Field rationale:**
- `timestamp` (`Instant`) — correlate with logs during debugging
- `status` (`int`) — machine-readable (`if (resp.status === 404)`)
- `error` (`String`) — human-readable reason phrase ("Not Found")
- `message` (`String`) — specific actionable text
- `path` (`String`) — which URI failed
- `fieldErrors` (`Map<String, String>`) — nullable; only for validation errors

### Why `of` factory (not direct constructor)

```java
public static ErrorResponse of(int status, String error, String message, String path) {
    return new ErrorResponse(Instant.now(), status, error, message, path, null);
}

public static ErrorResponse of(int status, String error, String message, String path, Map<String, String> fieldErrors) {
    return new ErrorResponse(Instant.now(), status, error, message, path, fieldErrors);
}
```

- `Instant.now()` encapsulated — caller doesn't repeat
- Null `fieldErrors` default for simple errors
- 2 overloads = clean call site
- Joshua Bloch's `of` convention: "create from raw values"

### `PageResponse<T>` design (7 fields, generic)

```java
public record PageResponse<T>(
    List<T> content,
    int page,
    int size,
    long totalElements,
    int totalPages,
    boolean hasNext,
    boolean hasPrevious
) {
    public static <T> PageResponse<T> from(Page<T> page) { ... }
}
```

### Why wrap Spring's `Page<T>`

Spring's native `Page<T>` JSON has:
- Nested `pageable` object (leaks Spring internals)
- Redundant fields (`number` + `pageable.pageNumber`)
- Confusing names (`last` for `isLastPage`)
- Version-unstable (Spring JSON format changed across versions)

Our wrapper = 7 flat fields, stable API contract, no leakage.

### Why `from` factory (not `of`)

- `of` = create from raw values (`List.of(1,2,3)`)
- `from` = convert from existing object (`Date.from(Instant)`, `Instant.from(ZonedDateTime)`)

Converting `Page<T>` → `PageResponse<T>` = **derivation semantic** → `from` fits.

### Why `long totalElements` (not int)

Large tables (2B+ rows) → `int` overflow. Database counts always `long`.

### Why generic `<T>`

Reuse across entities:
- `PageResponse<UserResponse>` (MT17 users list)
- `PageResponse<RefreshTokenResponse>` (future)
- `PageResponse<AuditLogResponse>` (future)

Without generics: N entities = N PageResponse classes (DRY violation).

---

## `@RestControllerAdvice` for centralized handling

### Problem without

Every controller writes:
```java
try {
    return userService.register(req);
} catch (ResourceAlreadyExistsException ex) {
    return ResponseEntity.status(409).body(/* manual ErrorResponse */);
} catch (Exception ex) {
    return ResponseEntity.status(500).body(/* manual */);
}
```

10 controllers × 5 methods × 4 exception types = **200 try-catches**. Error-prone, inconsistent, buries business logic.

### With `@RestControllerAdvice`

Single class catches all. Controllers clean:
```java
@PostMapping
public UserResponse register(@Valid @RequestBody CreateUserRequest req) {
    return userService.register(req);     // no try-catch
}
```

### `@RestControllerAdvice` = `@ControllerAdvice` + `@ResponseBody`

Combined meta-annotation — all handlers auto-return JSON via Jackson. Modern REST default.

### Spring's resolution flow

```
Controller throws ResourceNotFoundException
    ↓
Exception propagates up through method stack
    ↓
DispatcherServlet catches
    ↓
ExceptionHandlerExceptionResolver scans @RestControllerAdvice classes
    ↓
Finds @ExceptionHandler(ResourceNotFoundException.class) → invokes
    ↓
Returns ResponseEntity<ErrorResponse>
    ↓
Serialized to JSON, status 404 + body sent to client
```

### Resolution order — most specific wins

```
throw new ResourceNotFoundException(...);
    ↓
@ExceptionHandler(ResourceNotFoundException.class)   ← MATCH (specific) ✅
@ExceptionHandler(BusinessException.class)            ← loses
@ExceptionHandler(RuntimeException.class)             ← loses
@ExceptionHandler(Exception.class)                    ← safety net (last)
```

**Rule:** concrete types first in code order, `Exception.class` LAST as safety net.

---

## The 6 handlers (MT5 Phase 1 scope)

| # | Exception | HTTP | Trigger | Log level |
|---|---|---|---|---|
| 1 | `ResourceNotFoundException` | 404 | Service throws when entity missing | WARN |
| 2 | `ResourceAlreadyExistsException` | 409 | Service throws on duplicate | WARN |
| 3 | `MethodArgumentNotValidException` | 400 + fieldErrors | `@Valid @RequestBody` DTO validation fail | WARN |
| 4 | `ConstraintViolationException` | 400 + fieldErrors | `@Validated` on `@PathVariable`/`@RequestParam` fail | WARN |
| 5 | `MethodArgumentTypeMismatchException` | 400 + message | URL param type conversion fail | WARN |
| 6 (safety net) | `Exception` | 500 generic | Last resort — unhandled | ERROR + stack |

### Why 2 validation handlers (#3 vs #4) — SDE2 filter

Spring has **2 code paths** for validation:
- `@Valid` on `@RequestBody` DTO → `MethodArgumentNotValidException` (data binding infrastructure)
- `@Validated` on method params → `ConstraintViolationException` (bean validation infrastructure)

Different exception types, different introspection APIs:
- `MethodArgumentNotValidException`: `ex.getBindingResult().getFieldErrors()` → `FieldError` list
- `ConstraintViolationException`: `ex.getConstraintViolations()` → `ConstraintViolation` set

Both needed. Missing one → safety net catches → 500 instead of 400 (bad UX + alert fatigue).

### Why Handler 5 (TypeMismatch)

URL conversion fails (e.g., `/users/abc` for `@PathVariable Long id`):
- Without handler: default Spring response leaks internals ("Failed to convert 'String' to 'Long'")
- With handler: clean "Invalid value for parameter 'id'"

### Why safety net (#6) `Exception` not `Throwable`

- `Throwable` catches `Error` (OOM, StackOverflow) — we should NOT catch; JVM handles
- `Exception` catches all checked + unchecked except `Error` — sweet spot

### SECURITY: 500 response generic message

```java
// ❌ ANTI-PATTERN — leaks internals
.body(ErrorResponse.of(500, "...", ex.getMessage(), ...))

// ✅ CORRECT
.body(ErrorResponse.of(500, "...", "An unexpected error occurred", ...))
```

**Why critical:**
- NPE: `"Cannot invoke org.hibernate.internal.SessionFactoryImpl..."` → framework version + package leak
- SQLException: `"Column 'pswd_hash' not found"` → DB schema leak
- FileNotFoundException: `"/var/secrets/jwt.pem"` → file path leak
- Attacker uses for reconnaissance

Server-side `log.error("...", ex)` captures full stack (debugging); user-facing sanitized.

**OWASP A09:2021 — Security Logging and Monitoring Failures.**

---

## Log level strategy

```java
log.warn(...)       // business errors (400/404/409) — expected user mistakes
log.error(...)      // unexpected (500) — real problems, needs alert
```

**Why distinction:**
- Alerts fire on ERROR+. WARN for business errors → no false alerts
- Dashboards filter by level. 400s cluttering ERROR = alert fatigue
- Retention costs: ERROR often longer retention; downgrade business to WARN = cheaper

---

## `@Slf4j` from Lombok

Auto-generates:
```java
private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
```

- Field name `log` by convention
- Correct class binding (handler class name in logs)
- No manual logger declaration

---

## Final file structure (mirrors original identity)

```
src/main/java/com/commerce/identity/common/
├── exception/
│   ├── BusinessException.java             (abstract)
│   ├── ResourceNotFoundException.java
│   └── ResourceAlreadyExistsException.java
├── dto/
│   └── response/
│       ├── ErrorResponse.java             (record + 2 of factories)
│       └── PageResponse.java              (generic record + from factory)
└── advice/
    └── GlobalExceptionHandler.java        (6 handlers)
```

**+ MT3's `BaseEntity.java`** continues to live at `common/BaseEntity.java` (not under sub-sub-package).

---

## Phase 1 scope — security handlers come later

Original identity's `GlobalExceptionHandler` has **10 handlers** total:
- 6 basic (added MT5 equivalent — this MT)
- 4 security-related: `UsernameNotFoundException`, `DisabledException`, `BadCredentialsException`, `AuthenticationException`, `AccessDeniedException`

Security handlers added in **MT17-18** when SecurityConfig is wired. MT5 scope = basic 6 only.

---

## Common pitfalls (interview + personal)

### Pitfall 1: Typo in exception class name
`ResourceAlreadyPresentException` vs `ResourceAlreadyExistsException` — catalog MT5 learning. Match original identity exactly.

### Pitfall 2: Field name typo in ErrorResponse record
`fieldsErrors` (plural "fields") vs `fieldErrors` (plural "errors", singular "field") — catalog MT5 learning.

### Pitfall 3: Missing `spring-boot-starter-validation`
`ConstraintViolationException` class not found error. Opt-in starter since Spring Boot 2.3+.

### Pitfall 4: `javax.*` imports (Spring Boot 3)
Spring Boot 3 uses `jakarta.*` namespace. Old examples trip on this.

### Pitfall 5: `ex.getMessage()` in 500 safety net
Security leak. Always generic user-facing message; server logs capture full stack via `log.error("...", ex)`.

### Pitfall 6: `Exception.class` handler NOT last
Resolution order — Spring picks first match. Safety net before specific handlers = specific handlers never fire.

### Pitfall 7: Only `MethodArgumentNotValidException` handler (missing `ConstraintViolationException`)
`@Validated` param validation falls to safety net → 500 instead of 400.

### Pitfall 8: Duplicate method names in handler class
Technically overloading works, semantically confusing. Each handler method = unique descriptive name.

---

## Done criteria (met)

- [x] 6 files under `common/` present
- [x] `spring-boot-starter-validation` dep added
- [x] 6 handlers in GlobalExceptionHandler
- [x] `Exception.class` safety net LAST
- [x] Safety net uses generic message (no `ex.getMessage()` leak)
- [x] `fieldErrors` field name correct (not `fieldsErrors`)
- [x] `ResourceAlreadyExistsException` class name (not `Present`)
- [x] Record DTOs with static factories
- [x] `jakarta.*` imports
- [x] `./mvnw test` → `ControllerAdvice beans: 1 @ExceptionHandler` in log, clean boot

---

## Source session

- Session date: 2026-11-28
- MT: identity-service-v2 MT5 (common/ layer)
- Files built: `common/exception/{BusinessException, ResourceNotFoundException, ResourceAlreadyExistsException}.java`, `common/dto/response/{ErrorResponse, PageResponse}.java`, `common/advice/GlobalExceptionHandler.java`, `pom.xml` (validation starter)
- Related MASTER_PLAN entry: Phase 1, MT5 ✅
- Reference: `identity-service/src/main/java/com/commerce/identity/common/` (original pattern source)
