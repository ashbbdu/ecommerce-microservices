# MT5 — The `common/` layer (exceptions + DTOs + global handler)

## One-line summary
Custom exception hierarchy (`BusinessException` abstract base + concrete subclasses), `ErrorResponse` and `PageResponse<T>` records, and a `@RestControllerAdvice` handler mapping exceptions → consistent 4xx/5xx JSON.

---

## Exception hierarchy

```
BusinessException (abstract, extends RuntimeException)
├── ResourceNotFoundException   (concrete) → 404
└── ResourceAlreadyExistsException (concrete) → 409
```

**Only the base is abstract.** Leaves must be concrete (abstract = can't throw).

**Why extend `RuntimeException` (unchecked)?** Domain errors aren't recoverable at the call site — they bubble to the handler. Checked exceptions clutter controller signatures and Spring doesn't love them.

**Why one base + specific subclasses?** `catch (BusinessException e)` can handle any domain error uniformly. `catch (RuntimeException e)` is too broad (catches NPE too).

---

## `ErrorResponse` — the one-shape error payload

```java
public record ErrorResponse(
    Instant timestamp,
    int status,
    String error,
    String message,
    String path,
    Map<String, String> fieldErrors
) {
    public static ErrorResponse of(int status, String error, String message, String path) {
        return new ErrorResponse(Instant.now(), status, error, message, path, null);
    }

    public static ErrorResponse of(int status, String error, String message, String path, Map<String, String> fieldErrors) {
        return new ErrorResponse(Instant.now(), status, error, message, path, fieldErrors);
    }
}
```

**Every error, every endpoint, same JSON shape.** Clients write one parser.

`fieldErrors` is `null` unless it's a bean-validation error.

---

## `PageResponse<T>` — API-stable pagination

Don't leak Spring Data's `Page` into your API. Wrap it:

```java
public record PageResponse<T>(
    List<T> content,
    int page,
    int size,
    long totalElements,     // ← long, NOT int (Page.getTotalElements returns long)
    int totalPages,
    boolean hasNext,
    boolean hasPrevious
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
            page.getContent(),
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),       // NOT getNumberOfElements (that's the page count)
            page.getTotalPages(),
            page.hasNext(),
            page.hasPrevious()
        );
    }
}
```

Controller: `return PageResponse.from(repo.findAll(pageable));` — one line.

---

## `GlobalExceptionHandler` — the handler set

| Exception | Status | Log level |
|---|---|---|
| `ResourceNotFoundException` | 404 | WARN |
| `ResourceAlreadyExistsException` | 409 | WARN |
| `MethodArgumentNotValidException` (bean validation on `@RequestBody`) | 400 | WARN |
| `ConstraintViolationException` (`@Validated` on controller params) | 400 | WARN |
| `Exception` (catch-all) | 500 | **ERROR + full stack** |

**Logging policy:**
- 4xx = WARN (client's fault, visible but not pageable).
- 5xx = ERROR + stack (our fault, pages someone).
- **Never log the user's password, JWT, or raw request body.**

---

## The 500 handler — don't leak

```java
@ExceptionHandler(Exception.class)
public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
    log.error("Unhandled exception at {}", request.getRequestURI(), ex);
    return ResponseEntity.status(500).body(
        ErrorResponse.of(500, "Internal Server Error",
                         "An unexpected error occurred",       // ← generic
                         request.getRequestURI())
    );
}
```

**NOT `ex.getMessage()`** — could leak SQL fragments, internal paths, stack elements. Generic text to client, full stack to logs.

---

## The merge-function question (interview trap)

In the validation handler:
```java
Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
    .collect(Collectors.toMap(
        FieldError::getField,
        FieldError::getDefaultMessage,
        (a, b) -> a   // ← when does this fire?
    ));
```

**Not** when two different fields have errors (different keys, no collision).

**It fires** when ONE field has multiple failing constraints:
```java
@NotBlank @Size(min=8) @Pattern(...) String password;
```
Send `""` → all three constraints fail → three `FieldError`s with `getField() == "password"` → collector hits "password" three times → merge function picks which one to keep.

`(a, b) -> a` = keep first. Alternatives: `(a, b) -> b` (last), `(a, b) -> a + "; " + b` (concatenate), or `Collectors.groupingBy` + `List<String>` (every error — most informative).

---

## Interview Q&A

**Q: How does your global error handling work?**
**A:** One `@RestControllerAdvice` with per-exception handlers. Custom `BusinessException` hierarchy maps to specific statuses — `ResourceNotFoundException` → 404, `ResourceAlreadyExistsException` → 409. Bean-validation → 400 with per-field errors in the response. Catch-all `Exception` → 500 with a generic message (never leaks the exception message to the client). 4xx logs at WARN, 5xx at ERROR with stack.

**Q: Why not just return `ex.getMessage()` on 500?**
**A:** Information leakage. Exception message might contain SQL fragments, file paths, internal class names — all helpful to an attacker mapping internals. Generic "An unexpected error occurred" for the client, full stack trace to logs for me.

**Q: Why `@RestControllerAdvice` and not try/catch in controllers?**
**A:** DRY + consistency. Centralizing means one place to change the payload shape, impossible to forget to catch a case in a new controller, and non-domain exceptions still get caught by the fallback 500 handler.

---

## Gotchas
- Returning HTTP status that doesn't match the body status field (we hit this: `HttpStatus.CREATED` with a conflict body). Use `HttpStatus.XXX.getReasonPhrase()` + `.value()` from one enum to prevent drift.
- Making exception leaf classes `abstract` → can't throw them → silent dead code until something tries.
- Pre-exposure of `fieldErrors` field name in client docs = contract. Rename later = breaking change.
