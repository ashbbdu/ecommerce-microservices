# MT10 — `UserController` + register endpoint

## One-line summary
`@RestController` at `/api/v1/users`. `POST` with `@Valid @RequestBody CreateUserRequest`. Returns `ResponseEntity<UserResponse>` with **201 Created** + `Location` header via `ServletUriComponentsBuilder`.

---

## The end-to-end flow

```
curl -X POST /api/v1/users (JSON)
    ↓
DispatcherServlet (Spring MVC)
    ↓
RequestMappingHandlerMapping (finds UserController.register)
    ↓
HandlerAdapter (invokes it)
    ↓
@Valid triggers Jakarta validation on CreateUserRequest
    ↓
UserService.register(dto)
    ↓
UserRepository.save → MySQL insert
    ↓
UserMapper.toResponse(saved)
    ↓
ResponseEntity<UserResponse> with 201 + Location header
    ↓
Jackson serializes to JSON
    ↓
HTTP response to client
```

---

## Code shape

```java
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping
    public ResponseEntity<UserResponse> register(@Valid @RequestBody CreateUserRequest request) {
        UserResponse created = userService.register(request);
        URI location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(created.id())
            .toUri();
        return ResponseEntity.created(location).body(created);
    }
}
```

---

## `@RestController` vs `@Controller`

| | `@Controller` | `@RestController` |
|---|---|---|
| Return value interpretation | View name (JSP/Thymeleaf) | Serialized to JSON/XML |
| Use case | HTML apps | REST APIs |

`@RestController = @Controller + @ResponseBody` on every method.

---

## URL versioning — `/api/v1/users`

- `/api/` — distinguishes HTTP API from browser pages. Gateway/routing-friendly.
- `/v1/` — URL-based versioning. Breaking changes get `/v2/users` alongside. Alternatives (`Accept` header-based) are purer but harder to debug. URL versioning wins on operability.
- `/users` — plural noun, lowercase, no trailing slash. REST convention.

---

## Why 201 (not 200) on create

| Status | Meaning |
|---|---|
| 200 OK | "Success, no implication about resource creation" |
| **201 Created** | **"New resource created, here's its location in the `Location` header"** |

Smart clients see 201 → invalidate list caches, read `Location` for the new URL.

---

## `Location` header via `ServletUriComponentsBuilder`

**Wrong — hardcoded:**
```java
URI location = URI.create("/api/v1/users/" + created.id());
```
Breaks if: controller moves to different base path, reverse proxy adds prefix, version string changes.

**Right — `fromCurrentRequest()`:**
```java
URI location = ServletUriComponentsBuilder
    .fromCurrentRequest()           // "http://host:8081/api/v1/users"
    .path("/{id}")                   // append /{id}
    .buildAndExpand(created.id())
    .toUri();
```

Reads actual request URI at runtime (scheme, host, port, context path). Reverse-proxy-aware.

---

## `@Valid` vs `@Validated`

- `@Valid` — Jakarta annotation. For `@RequestBody` DTOs. **Use this.**
- `@Validated` — Spring annotation. For `@PathVariable`/`@RequestParam` method-level validation. Put on controller class if needed.

For MT10: `@Valid @RequestBody CreateUserRequest`.

---

## `@RequestBody` + Jackson deserialization

Spring + Jackson converts incoming JSON → `CreateUserRequest` record. **Record binding is automatic in SB 3.x** — Jackson uses the canonical constructor and matches JSON keys to component names.

Different key name? Add `@JsonProperty("email_address")` on the component.

---

## Why return `UserResponse`, never `UserEntity`

- API stability — DTOs are the contract, entities can change via migrations.
- Security — entity has `passwordHash`, DTO doesn't.
- Lazy-loading — entities with lazy relationships serialize incompletely once the transaction closes (`LazyInitializationException`).

---

## Interview Q&A

**Q: Why 201 instead of 200?**
**A:** 201 means "new resource created, here's where to find it (Location header)." 200 means "success, no implication about creation." Precision helps clients: smart clients see 201 → invalidate list caches + follow Location to GET the new resource.

**Q: Why `ServletUriComponentsBuilder` and not just string concatenation?**
**A:** `fromCurrentRequest()` reads the actual request URI at runtime — scheme, host, port, context path. Behind a reverse proxy with a prefix, hardcoded URIs produce wrong paths. The builder reads what the client actually hit.

**Q: `@Valid` vs `@Validated`?**
**A:** `@Valid` is Jakarta's — triggers validation on `@RequestBody`. `@Validated` is Spring's — supports validation groups and method-level validation on `@PathVariable`/`@RequestParam`. For a request body DTO, `@Valid`.

---

## Gotchas
- Forgot `@Valid` → validation annotations on the DTO are ignored, bad data reaches the service.
- Returning `UserEntity` from the controller → leaks `passwordHash` into the response. Always DTO.
- Hardcoded `URI.create("/api/v1/users/" + id)` → breaks behind reverse proxies.
- `/api/v1/users/` with trailing slash is a different path than `/api/v1/users` — some servers 404 one of them. Pick no-trailing-slash.
