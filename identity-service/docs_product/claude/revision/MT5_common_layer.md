# MT5 — Common Layer (exceptions + DTOs + GlobalExceptionHandler)

> **Covers:** product-service MT5 (exception hierarchy, response DTOs, centralized exception handling).
> **Concepts:** Custom exception design, abstract base classes, `@RestControllerAdvice`, `@ExceptionHandler` method anatomy, Jakarta Bean Validation (two code paths), `MethodArgumentTypeMismatchException`, HTTP status mapping, 500-response security, Java records as DTOs, generics, static factory conventions (`of` vs `from`), Spring validation starter.
> **Prerequisite:** MT4 (Flyway).
> **Follow-up:** MT6 (ProductEntity).

---

## Part A — Why custom exceptions (vs generic `RuntimeException`)

### Bad option 1: return null
```java
return productRepository.findById(id).orElse(null);
```
Caller ko null check karna padta everywhere. Bhoola → NPE → 500 Internal Server Error. "Not found" se semantically alag, user confused.

### Bad option 2: throw generic RuntimeException
```java
throw new RuntimeException("Product not found: " + id);
```
Framework kaise jaane "404 hai, 500 nahi"? Generic handler lagayega → sab errors (NPE, IllegalArgument, business "not found") same treatment — mixed bag.

### Good: domain-specific exception
```java
throw new ResourceNotFoundException("Product not found with id: " + id);
```

Advantages:
- Specific semantic meaning — exception name batata scenario
- Type-safe handler mapping — `@ExceptionHandler(ResourceNotFoundException.class)` → 404
- IDE refactor-friendly
- Alag log level/format per type

### Interview framing
> *"Custom exception hierarchy mein abstract base class pattern deliberate hai: direct instantiation prevent karta hai (every error has semantic subclass), aur cross-cutting concerns ke liye pivot point banata hai — metrics, logging, auditing sab business exceptions pe easily lage ja sakte hain. Spring framework ki own exception hierarchy same pattern follow karti hai (`DataAccessException` → `EmptyResultDataAccessException`, `DuplicateKeyException`, etc.)."*

---

## Part B — Exception hierarchy design

```
java.lang.RuntimeException (JDK)
    ↓
BusinessException (abstract)      ← domain errors ka marker
    ↓
├── ResourceNotFoundException           → 404
├── ResourceAlreadyExistsException      → 409
├── (future) InvalidOperationException  → 400
├── (future) UnauthorizedActionException → 403
└── (future) ExternalServiceException   → 502
```

### Why `BusinessException` abstract?

```java
public abstract class BusinessException extends RuntimeException { ... }
```

Two reasons:
1. **Direct instantiation prevent** — `throw new BusinessException(...)` compile error. Forces specific subclass selection.
2. **Semantic grouping / cross-cutting pivot** — common handler for all business errors (metrics, structured logging) ek jagah.

### Why extend `RuntimeException`, not `Exception`?

| Type | Compile-time check | Industry use |
|---|---|---|
| **Checked** (`extends Exception`) | Must declare `throws` or try-catch | Rarely for business errors — pollutes method signatures |
| **Unchecked** (`extends RuntimeException`) | No compile requirement | Spring, Hibernate, JPA convention |

Business errors unchecked rakhte hain caller chain cleanliness ke liye. Spring `@ExceptionHandler` runtime pe match karta — `throws` declaration needed nahi.

---

## Part C — `@RestControllerAdvice` mechanism

### Why centralize?

Without — har controller mein try-catch boilerplate (10 controllers × 5 methods × 4 exception types = 200 try-catches). Inconsistent responses. Business logic obscured.

With `@RestControllerAdvice` — ek centralized class, controllers clean:
```java
@GetMapping("/products/{id}")
public ProductResponse getProduct(@PathVariable Long id) {
    return mapper.toResponse(productService.getById(id));
    // Agar ResourceNotFoundException phenki, GlobalExceptionHandler pakad lega
}
```

### `@ControllerAdvice` vs `@RestControllerAdvice`

| Annotation | Behavior |
|---|---|
| `@ControllerAdvice` | Classic. Handler methods return **view names** (Thymeleaf). For JSON, har method pe `@ResponseBody` lagana padta. |
| `@RestControllerAdvice` | `@ControllerAdvice` + `@ResponseBody` combined. **All handlers auto-return JSON.** |

Modern REST APIs ke liye `@RestControllerAdvice` default.

### Spring's handler resolution

```
HTTP Request → DispatcherServlet → HandlerMapping → Controller
    ↓ Controller throws ResourceNotFoundException
    ↓ Exception propagates
DispatcherServlet catches
    ↓
HandlerExceptionResolver chain → ExceptionHandlerExceptionResolver
    ↓ finds matching @ExceptionHandler
    ↓ invokes method
ResponseEntity<ErrorResponse> returned → serialized to JSON → 404 to client
```

### Resolution order (most-specific wins)

```java
throw new ResourceNotFoundException("...");
    ↓
@ExceptionHandler(ResourceNotFoundException.class)    ← MATCH (most specific) ✅
@ExceptionHandler(BusinessException.class)             ← also matches, loses
@ExceptionHandler(RuntimeException.class)              ← also matches, loses
@ExceptionHandler(Exception.class)                     ← safety net (last resort)
```

**Rule:** concrete types first, catch-all `Exception.class` last.

### Scope control

```java
@RestControllerAdvice                                            // all controllers
@RestControllerAdvice(basePackages = "com.commerce.catalog.product")  // specific package
@RestControllerAdvice(annotations = RestController.class)         // specific annotation
@RestControllerAdvice(assignableTypes = ProductController.class)  // specific class
```

### Interview framing
> *"`@RestControllerAdvice` cross-cutting exception handling provide karta hai — `@RestController` se thrown exceptions ko catch karta hai centrally, aur `ResponseEntity` return karke proper HTTP response banata hai. Spring most-specific-match resolution use karta hai: `ResourceNotFoundException` ka handler `BusinessException` ke handler pe prefer hoga. Final `@ExceptionHandler(Exception.class)` safety net banta hai unhandled cases ke liye (500 Internal Server Error)."*

---

## Part D — `ErrorResponse` DTO design

### Shape

```json
{
    "timestamp": "2026-11-28T10:00:00Z",
    "status": 404,
    "error": "Not Found",
    "message": "Product not found with id: 42",
    "path": "/api/v1/products/42",
    "fieldErrors": null
}
```

### Field rationale

| Field | Type | Purpose |
|---|---|---|
| `timestamp` | `Instant` | Debugging — correlate with logs |
| `status` | `int` | Machine-readable (`if (status === 404)`) |
| `error` | `String` | Human-readable ("Not Found") |
| `message` | `String` | Specific actionable message |
| `path` | `String` | Which URI failed |
| `fieldErrors` | `Map<String, String>` | Validation — field → error message (nullable) |

### Why Java `record`?

Record (Java 14+) auto-generates:
- Immutable fields (private final)
- All-args constructor
- Accessors (`.timestamp()`, not `.getTimestamp()`)
- `equals()` + `hashCode()` (field-by-field)
- `toString()`

**Restrictions:**
- Cannot extend other classes
- Cannot be abstract
- All fields final
- Can implement interfaces ✅, static methods ✅, compact constructor (for validation) ✅

### Why static factory methods?

```java
public static ErrorResponse of(int status, String error, String message, String path) {
    return new ErrorResponse(Instant.now(), status, error, message, path, null);
}

public static ErrorResponse of(int status, String error, String message, String path, Map<String, String> fieldErrors) {
    return new ErrorResponse(Instant.now(), status, error, message, path, fieldErrors);
}
```

- `Instant.now()` factory ke andar — DRY
- `null` default for fieldErrors — cleaner call site
- Method overloading — right signature by param count

**Convention:** `of` = create from raw values (Joshua Bloch's Effective Java Item 1). Alternatives: `from` (convert from object), `valueOf` (parse string/primitive), `copyOf` (defensive copy).

### Why `fieldErrors` as `Map<String, String>`?

Alternatives rejected:
- `List<FieldError>` — needs nested inner class, more code
- `List<String>` — frontend has to parse "field: message" strings, ugly
- `Map<String, List<String>>` — supports multiple errors per field (we use merge-first `(a,b) -> a` to simplify)

`Map<String, String>` fit:
- Direct JSON object serialization — `response.fieldErrors.name` on frontend
- Field highlight friendly — form UI easy
- Compact, readable

### RFC 7807 note

RFC 7807 "Problem Details for HTTP APIs" is the IETF standard for error responses. Spring 6+ has built-in `ProblemDetail` support. We use custom shape because:
- `fieldErrors` (multi-error validation) cleaner than RFC 7807's `instance` + extensions
- Flat structure easier to version
- Identity-service pattern consistency

Interview-worthy: "we considered RFC 7807 but chose custom shape for `fieldErrors` support and simpler versioning."

---

## Part E — `PageResponse<T>` DTO

### Why wrap Spring's `Page<T>`?

Spring's native `Page<T>` serializes to ugly nested JSON:
```json
{
    "content": [...],
    "pageable": { "pageNumber": 0, "sort": {...}, ... },   // internal leak
    "last": false, "totalElements": 100, "size": 10, "number": 0,
    "sort": {...},                                          // duplicated
    "numberOfElements": 10, "empty": false                  // redundant
}
```

Problems:
- Spring internals exposed (`pageable`)
- Redundant fields (`number` + `pageable.pageNumber`)
- Confusing names (`last`, `numberOfElements`)
- Version-unstable (Spring JSON format changed across versions)
- Entity direct-serialization risk (bypasses mapper)

### Our shape (stable, minimal)

```json
{
    "content": [...],
    "page": 0,
    "size": 10,
    "totalElements": 100,
    "totalPages": 10,
    "hasNext": true,
    "hasPrevious": false
}
```

7 fields, no nesting, zero Spring leakage. Frontend contract stable across Spring upgrades.

### Field design decisions

- `page` (not `number`) — explicit intent
- `totalElements` is `long` (not `int`) — 2B+ row safe
- `hasNext`/`hasPrevious` (not `isFirst`/`isLast`) — actionable for pagination buttons
- 0-indexed `page` — matches Spring default, SQL offset convention
- No `sort` field — client already knows (they requested), lean response
- No `empty`/`numberOfElements` — `content.length` same info

### Generic `<T>`

```java
public record PageResponse<T>(List<T> content, ...) { ... }
```

`<T>` = type parameter. Compile-time any type can slot in:
- `PageResponse<ProductResponse>`
- `PageResponse<UserResponse>`
- `PageResponse<OrderResponse>`

Without generics: N types = N PageResponse classes (DRY violation).

With generics: ek definition, type-safe infinite reuse. Compiler enforces `List<T>` type.

### Static factory `from(Page<T>)`

```java
public static <T> PageResponse<T> from(Page<T> page) {
    return new PageResponse<>(
        page.getContent(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages(),
        page.hasNext(),
        page.hasPrevious()
    );
}
```

- Method-level `<T>` generic declaration — type variable introduced for this method
- `from` naming (not `of`) — **convention: `from` = convert from existing object; `of` = create from raw values**
- Diamond operator `new PageResponse<>(...)` — compiler infers T

### Interview framing
> *"`<T>` method-level generic declaration method-scope type variable introduce karta hai, enabling type-safe conversion jahan compiler input (`Page<T>`) se return (`PageResponse<T>`) ki T infer kar sake. `from` convention `of` se semantically alag — `from` convert-from-existing-object (Date.from, Instant.from), `of` create-from-raw-values (List.of, Map.of). Call site readability ke liye distinction important: `PageResponse.from(springPage)` reads as 'derived from this Page'."*

---

## Part F — The 6 GlobalExceptionHandler methods

| # | Exception | HTTP | Trigger | Log level |
|---|---|---|---|---|
| 1 | `ResourceNotFoundException` | 404 | Service throws when entity missing | WARN |
| 2 | `ResourceAlreadyExistsException` | 409 | Service throws on duplicate | WARN |
| 3 | `MethodArgumentNotValidException` | 400 + fieldErrors | `@Valid @RequestBody` DTO validation fail | WARN |
| 4 | `ConstraintViolationException` | 400 + fieldErrors | `@Validated` on `@PathVariable`/`@RequestParam` fail | WARN |
| 5 | `MethodArgumentTypeMismatchException` | 400 + message | URL param type conversion fail (`/products/abc` for `Long`) | WARN |
| 6 (safety net) | `Exception` | 500 generic | Last resort — any unhandled exception | ERROR + stack |

### Handler 3 vs 4 — same symptom (400), different Spring code paths

```java
@Valid @RequestBody CreateProductRequest     → MethodArgumentNotValidException
@Validated @RequestParam / @PathVariable     → ConstraintViolationException
```

Different exception types, different introspection APIs:
- `MethodArgumentNotValidException`: `ex.getBindingResult().getFieldErrors()` → `FieldError` list
- `ConstraintViolationException`: `ex.getConstraintViolations()` → `ConstraintViolation` set

Both handlers needed. Missing one → safety net (500) catches → bad UX + alert fatigue.

### Handler 5 — `MethodArgumentTypeMismatchException`

Triggers when Spring can't convert URL segment to target type:
- `/products/abc` with `@PathVariable Long id` → `NumberFormatException` wrapped
- `/orders?status=INVALID` for enum type
- `/products?createdAt=notadate` for Instant

Without handler: Spring default leaks internal types ("Failed to convert 'java.lang.String' to 'java.lang.Long'") — security weakness. Our handler = clean user-facing message.

---

## Part G — SECURITY: 500 responses must be generic

### Anti-pattern
```java
@ExceptionHandler(Exception.class)
public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, ...) {
    return ResponseEntity
        .status(500)
        .body(ErrorResponse.of(500, "...", ex.getMessage(), ...));  // ❌ LEAK
}
```

### Why wrong
`ex.getMessage()` unexpected exceptions mein internals expose kar sakta:
- NPE: `"Cannot invoke org.hibernate.internal.SessionFactoryImpl.getCurrentSession()"` → framework version + package structure leak
- SQLException: `"Column 'pswd_hash' not found"` → DB schema leak
- FileNotFoundException: `"/var/secrets/jwt.pem not readable"` → file path leak
- Attacker uses these for reconnaissance

### Correct
```java
.body(ErrorResponse.of(500, "...", "An unexpected error occurred", ...));  // ✅ generic
```

Server-side logs still capture full exception (`log.error("...", ex)` → stack trace). User-facing response sanitized.

### Interview framing
> *"500 Internal Server Error responses mein `exception.getMessage()` **never include** — security concern. Unexpected exceptions internal details (DB schema, file paths, framework versions, SQL fragments) expose kar sakte hain jo attackers ko reconnaissance mein help karte. Server-side logs mein full stack trace capture karo (`log.error(..., ex)`), but user-facing response generic rakho. OWASP A09:2021 'Security Logging and Monitoring Failures' directly related."*

---

## Part H — Logging strategy

### Log levels per handler type

| Level | When | Purpose |
|---|---|---|
| **WARN** | Business errors (404, 409, 400) | Expected user mistakes — not bugs |
| **ERROR** | Unhandled `Exception` | Real problems — needs alert |

### Why distinction matters

- Production alerts fire on ERROR+. WARN for business errors → no false alerts
- Error dashboards filter by level. 400s cluttering ERROR = alert fatigue
- Costs: ERROR often has longer retention → cheaper to downgrade business errors to WARN

### `@Slf4j` (Lombok)

Generates:
```java
private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
```

Field name `log` by convention — all codebases use it.

---

## Part I — `spring-boot-starter-validation` dep

### Why separate starter (Spring Boot 2.3+)?

Before 2.3: `spring-boot-starter-web` transitively pulled validation. After 2.3: opt-in via `spring-boot-starter-validation`.

Reason: starter minimalism. Projects that don't use validation (event consumers, pure REST clients) shouldn't ship 2MB+ Hibernate Validator.

### What it includes

| Library | Purpose |
|---|---|
| `jakarta.validation:jakarta.validation-api` | Validation API (`@NotNull`, `@Size`, `ConstraintViolationException`) |
| `org.hibernate.validator:hibernate-validator` | Reference implementation |
| `org.glassfish:jakarta.el` | Expression Language for dynamic error messages |

### Common bug

Upgrading from Boot 2.x to 3.x: `@Valid` silently stops working if validation starter missing. Fix: add explicit starter.

### Interview framing
> *"Spring Boot 2.3+ se `spring-boot-starter-validation` alag starter ban gaya hai — pehle starter-web ke saath auto-pulled tha. Reason: starter minimalism. Opt-in model: validation chahiye → starter-validation add karo explicitly. Common bug: Boot 2.3+ upgrade pe `@Valid` silently work karna band ho jata hai agar validation starter miss ho."*

---

## Part J — `jakarta.*` vs `javax.*` imports

### Spring Boot version → namespace

| Spring Boot | Validation package |
|---|---|
| 2.x | `javax.validation.*` |
| 3.x (our 3.3.5) | `jakarta.validation.*` |

Reason: Java EE → Jakarta EE rename (Oracle trademark issue). Spring Boot 3 fully switched.

### Common bug

IDE autocomplete picks up old `javax.validation.ConstraintViolationException` from classpath artifacts — compile error or runtime "class not found." Always verify `jakarta.*`.

---

## Part K — Design decisions NOT encoded (future enhancements)

- No `errorCode` field (e.g., `"PROD-NOT-FOUND"`) — add for i18n or client-side error categorization
- No `traceId` field — correlation ID (identity MT23 will add); add here when MT23 lands
- No compact constructor validation in records — YAGNI
- No `@TransactionalEventListener` for error metrics — later
- No RFC 7807 `type` URI — custom shape chosen

---

## Quick revision checklist

- [ ] Custom exceptions: abstract `BusinessException` → concrete subclasses, extends `RuntimeException` (unchecked)
- [ ] Why abstract: prevent direct `throw new BusinessException(...)`; semantic grouping
- [ ] `@RestControllerAdvice` = `@ControllerAdvice` + `@ResponseBody` (auto JSON return)
- [ ] Exception resolution: most-specific `@ExceptionHandler` wins; `Exception.class` last (safety net)
- [ ] `@ExceptionHandler` method name arbitrary; Spring matches by annotation
- [ ] Spring auto-injects `HttpServletRequest` as handler param
- [ ] `ErrorResponse` record: 6 fields, `of(...)` static factories with 4/6-arg overloads
- [ ] `PageResponse<T>` generic record, `from(Page<T>)` static factory, 7 flat fields
- [ ] Factory naming: `of` = create from raw, `from` = convert from object (Bloch's Effective Java)
- [ ] Two validation paths: `@Valid @RequestBody` → `MethodArgumentNotValidException`; `@Validated @PathVariable/@RequestParam` → `ConstraintViolationException`
- [ ] Both need separate handlers (different Spring code paths, same 400 response)
- [ ] `MethodArgumentTypeMismatchException` for URL type conversion failures
- [ ] 500 safety net must use generic message — NEVER `ex.getMessage()` (security)
- [ ] Log levels: WARN for business errors (400/404/409), ERROR for unhandled (500)
- [ ] `jakarta.*` imports (Spring Boot 3.x), NOT `javax.*`
- [ ] `spring-boot-starter-validation` explicit dep (not auto-pulled since Boot 2.3)

---

## Source session

- Session date: 2026-11-27 to 2026-11-28
- MT: product-service MT5 (common/ layer)
- Files built: `common/exception/{BusinessException, ResourceNotFoundException, ResourceAlreadyExistsException}.java`, `common/dto/response/{ErrorResponse, PageResponse}.java`, `common/advice/GlobalExceptionHandler.java`, `pom.xml` (validation starter)
- Related MASTER_PLAN entry: Phase 1, MT5 ✅
- Related revision notes: [MT1 scaffolding](MT1_project_scaffolding.md), [MT2 config layering](MT2_config_layering.md), [MT3 base entity + auditing](MT3_base_entity_and_auditing.md), [MT4 Flyway v1](MT4_flyway_v1_migration.md)
