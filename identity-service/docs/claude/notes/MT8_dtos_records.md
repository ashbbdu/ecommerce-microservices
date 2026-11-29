# MT8 — DTOs as records (`CreateUserRequest` + `UserResponse`)

## One-line summary
Java records as request/response DTOs. Validation annotations on request. Password NEVER in response. `CreateUserRequest.toString()` overridden to exclude password.

---

## Why DTOs separate from entities

| Entity (`UserEntity`) | DTO |
|---|---|
| Persistence shape | API shape |
| Has `passwordHash` | Must not expose it |
| Can rename columns via migration | Can't rename JSON fields (clients break) |
| Trust the DB | Validate at the boundary |

**Rule:** controllers return DTOs, never entities.

---

## Why records (not classes) for DTOs

```java
public record CreateUserRequest(
    @NotBlank @Email @Size(max = 100) String email,
    @NotBlank @Size(min = 8, max = 100) String password,
    @NotBlank @Size(max = 100) String firstName,
    @NotBlank @Size(max = 100) String lastName
) {}
```

Records give you for free:
- Private final fields
- Canonical all-args constructor
- Accessors (named `email()` not `getEmail()`)
- `equals`/`hashCode` based on all components
- `toString` with all components
- Immutable

Perfect for DTOs:
- DTOs are **value objects** — content matters, identity doesn't.
- Immutability prevents middleware mutation bugs.
- Zero boilerplate.

| Use record | Use class |
|---|---|
| Value object (DTO, config) | Entity (identity) |
| Immutable | Mutable state |
| Value-based equality | Identity-based equality |
| No inheritance | Needs `extends` |

---

## The password `toString` trap

Records' auto-generated `toString` includes **every component**. If anyone logs the request object:
```java
log.debug("Received: {}", createRequest);
// logs: CreateUserRequest[email=foo, password=mySuperSecret123!, firstName=...]
```

**Fix — override `toString`:**
```java
public record CreateUserRequest(...) {
    @Override
    public String toString() {
        return "CreateUserRequest[email=" + email + ", firstName=" + firstName
             + ", lastName=" + lastName + "]";
    }
}
```

Defense-in-depth. The day someone logs the request, you've saved yourself.

---

## Request vs response — what each contains

**`CreateUserRequest` (client → us):**
- `email`, `password` (plaintext — hashed in service), `firstName`, `lastName`
- NOT `role` (admin-assigned)
- NOT `enabled` (defaults false, admin approves)

**`UserResponse` (us → client):**
- `id`, `email`, `firstName`, `lastName`, `role`, `enabled`, `createdAt`, `updatedAt`
- NEVER `password` or `passwordHash`

---

## Validation annotations — on DTOs only

```java
@NotBlank @Email @Size(max = 100) String email,
@NotBlank @Size(min = 8, max = 100) String password,
```

- `@NotBlank` → not null, not empty, not whitespace-only.
- `@Email` → RFC-5321 format.
- `@Size(max = 100)` → match DB column length (prevents validation-passes-but-DB-rejects).

**Why NOT on entities:**
- Legacy rows failing new rules make reads fail.
- Double validation = double error paths.
- Entities = "trust the DB"; DTOs = "validate the boundary."

---

## Fires via `@Valid` on controller

```java
@PostMapping
public ResponseEntity<UserResponse> register(@Valid @RequestBody CreateUserRequest req) { ... }
```

- `@Valid` on `@RequestBody` → triggers Jakarta validation.
- On failure → Spring throws `MethodArgumentNotValidException` → `GlobalExceptionHandler` returns 400 with field errors.

---

## Enum serialization in `UserResponse`

```java
Role role,   // enum field
```

Jackson default: `Role.USER` → `"USER"` in JSON (enum `name()`). That's what we want.

**Never configure `SerializationFeature.WRITE_ENUMS_USING_INDEX`** — same catastrophe as `@Enumerated(ORDINAL)`.

---

## `Instant createdAt` in response

Jackson (with the time module auto-registered by Spring Boot) serializes `Instant` → ISO-8601: `"2026-10-20T14:30:00Z"`.

If you ever see `{"nano":..., "epochSecond":...}` → time module isn't registered.

---

## Interview Q&A

**Q: Why records for DTOs?**
**A:** Immutable by default, value-based equality is correct for API payloads, and the component syntax removes 20+ lines of boilerplate per class. Records express "this is a value, not an entity" at the type level.

**Q: Why does your `CreateUserRequest` override `toString`?**
**A:** Records auto-generate a `toString` that includes every component. For a request containing `password` (plaintext), that means plaintext passwords land in logs the first time anyone logs the object. Overriding to exclude password is defense-in-depth that costs 3 lines.

**Q: Why not just use the entity as the DTO?**
**A:** Three reasons. (1) Different shapes — entity has `passwordHash`, response must not expose it. (2) Different stability — entity columns can be renamed via migrations; JSON fields can't (clients parse by name). (3) Different security — returning the entity would leak the hash.

---

## Gotchas
- Record accessors: `req.email()`, not `req.getEmail()` — different from classes with `@Getter`.
- Can't extend another class with records (sealed from inheritance).
- Jackson needs no special config for record binding in SB 3+ — automatic via canonical constructor.
- Keep validation message defaults — frontends should key off field names, not message strings (localization).
