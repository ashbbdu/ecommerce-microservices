# MT8 — Request + Response DTOs

> **Covers:** product-service MT8 (`CreateProductRequest` + `ProductResponse` records with Jakarta Bean Validation).
> **Concepts:** Request vs Response DTO separation, Jakarta validation annotations, `@NotBlank` vs `@NotNull` vs `@NotEmpty`, `@Positive` vs `@Min`, custom validation messages, DTO sub-package structure, implicit `@Valid` wiring.
> **Prerequisite:** MT5 (records + validation starter), MT6 (ProductEntity).
> **Follow-up:** MT9 (Service + Mapper will use these DTOs).

---

## Part A — Why DTOs separate from entities

### Entity directly return karna anti-pattern — 4 problems

1. **Over-exposure** — internal fields (future `profitMargin`, `inventoryCount`) leak
2. **Lazy loading bugs** — `@ManyToOne(fetch=LAZY)` serialization triggers N+1 queries or `LazyInitializationException`
3. **Coupling** — DB schema change → API contract break
4. **Validation misplaced** — entity pe `@NotBlank` lagao toh existing rows validate ho jaate (migration headache); DTOs pe clean

Solution: entity ↔ DTO conversion via mapper (MT9).

### Why TWO DTOs (not one)?

**Anti-pattern:**
```java
record ProductDto(Long id, String name, BigDecimal price, Instant createdAt) { }
```

Problems:
- POST request mein `id` field present? Server assigns — should not be in request
- POST request mein `createdAt` field present? Auditing handles — should not be in request
- Validation ambiguous — client cannot be required to send `id`/`createdAt`

**Right pattern:** split by direction.

| | Request DTO | Response DTO |
|---|---|---|
| Direction | Client → Server | Server → Client |
| Contains | Only client-provided fields | All fields client should see |
| Validation | Yes (annotations) | No |
| Example | `CreateProductRequest(name, price, category, description)` | `ProductResponse(id, name, price, category, description, createdAt, updatedAt)` |

### Interview framing
> *"Request and response DTOs separate rakhna clean boundary principle hai. Request DTO sirf client-provided fields rakhti validation annotations ke saath. Response DTO outbound fields — auditing timestamps, server-assigned IDs, computed fields. Same DTO use karne pe field pollution hoti aur validation semantics confuse ho jate — 'id' response mein populated, request mein ignored, same type mein dono states valid lage. Separation design intent clear banata."*

---

## Part B — Jakarta Bean Validation annotations

| Annotation | Purpose | Example |
|---|---|---|
| `@NotNull` | Reject null | For non-string types |
| `@NotEmpty` | Reject null or empty | Rarely used |
| `@NotBlank` | Reject null, empty, whitespace-only | For user-input strings |
| `@Size(min=, max=)` | Length bounds | `@Size(max=255)` |
| `@Positive` | > 0 | For prices, counts |
| `@PositiveOrZero` | >= 0 | For discounts |
| `@Min(value)` / `@Max(value)` | Numeric bounds | `@Min(18)` for age |
| `@DecimalMin(value="0.01")` | Precise minimum decimal | For currency |
| `@Pattern(regexp=)` | Regex match | Phone, slugs |
| `@Email` | Valid email | User DTOs |

### `@NotBlank` vs `@NotNull` vs `@NotEmpty` — classic SDE2 filter

```java
@NotNull    → rejects: null                       accepts: "", "   ", "abc"
@NotEmpty   → rejects: null, ""                   accepts: "   ", "abc"
@NotBlank   → rejects: null, "", "   "            accepts: "abc"
```

**For user-visible strings always `@NotBlank`.** `@NotEmpty` whitespace-only pass kar deta — "   " semantically empty but technically length > 0.

### Interview framing
> *"`@NotNull`, `@NotEmpty`, `@NotBlank` subtly different — `@NotNull` only null check; `@NotEmpty` adds empty check (length > 0); `@NotBlank` adds whitespace trim. User-input strings ke liye hamesha `@NotBlank` — '   ' submit hone pe `@NotEmpty` miss karega, bug in production."*

### `@Positive` vs `@Min(1)` for BigDecimal

```java
@NotNull @Positive BigDecimal price      // ✅ accepts 0.01, 50000.00
@NotNull @Min(1) BigDecimal price        // ❌ rejects 0.50 (too strict)
```

**For money with decimals use `@Positive`** (strict > 0). `@Min(1)` integer-sense threshold — wrong for currency scale.

Alternative: `@DecimalMin(value = "0.01")` for exact minimum.

---

## Part C — `CreateProductRequest` structure

### What's in it
- `name` — required, non-blank, max 255 chars
- `description` — optional (nullable), max 10,000 chars
- `price` — required, positive BigDecimal
- `category` — required, non-blank, max 100 chars

### What's NOT in it (deliberate)
- `id` — server assigns via `@GeneratedValue`
- `createdAt`, `updatedAt` — JPA auditing handles
- No `sellerId` etc. — single-seller catalog for now

### File content

```java
package com.commerce.catalog.product.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record CreateProductRequest(

        @NotBlank(message = "Product name is required")
        @Size(max = 255, message = "Name must not exceed 255 characters")
        String name,

        @Size(max = 10_000, message = "Description must not exceed 10000 characters")
        String description,

        @NotNull(message = "Price is required")
        @Positive(message = "Price must be greater than 0")
        BigDecimal price,

        @NotBlank(message = "Category is required")
        @Size(max = 100, message = "Category must not exceed 100 characters")
        String category
) {}
```

### Line-by-line "why"

- **`dto/request/`** subpackage — direction-based separation
- `jakarta.validation.constraints.*` — Spring Boot 3.x (not `javax.*`)
- `record` — immutable, boilerplate-free
- `@NotBlank` on name + category — strict (reject whitespace)
- `@Size(max=255)` matches DB `VARCHAR(255)` — fail-fast before reaching DB
- `description` has `@Size(max=10_000)` but NO `@NotBlank` — nullable allowed (DB column nullable)
- `@NotNull @Positive` on price — not missing + strict positive
- Underscore numeric literal `10_000` — Java 7+ readability feature
- Custom `message = "..."` — appears in GlobalExceptionHandler's `fieldErrors` response

### Why custom messages matter

Default: `"must not be blank"`, `"must be positive"`
Custom: `"Product name is required"`, `"Price must be greater than 0"`

Custom messages:
- User-friendly (business language, not Java-speak)
- i18n-friendly later (`{product.name.required}` → message bundles)
- Testable (assert specific messages in `@WebMvcTest`)

---

## Part D — `ProductResponse` structure

### What's in it
All 7 fields client should see:
- `id` — server-assigned
- `name`, `description`, `price`, `category` — product data
- `createdAt`, `updatedAt` — audit timestamps

### What's NOT in it
- No validation annotations (server data is already valid)
- No `@JsonProperty` renames (JSON matches Java field names)
- No nested objects (flat for now; nest when Category becomes entity)

### File content

```java
package com.commerce.catalog.product.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        String category,
        Instant createdAt,
        Instant updatedAt
) {}
```

### Line-by-line "why"

- `dto/response/` — outbound direction
- No validation imports
- `Long` (not `long`) — nullable before persistence
- `BigDecimal` — money precision
- `Instant` — UTC-implicit timestamps (MT3 lesson)

---

## Part E — Sub-package structure

```
com.commerce.catalog.product/
├── ProductEntity.java
├── ProductRepository.java
├── (ProductService, ProductMapper — MT9)
├── (ProductController — MT10)
└── dto/
    ├── request/
    │   └── CreateProductRequest.java    ← MT8
    └── response/
        └── ProductResponse.java          ← MT8
```

### Why sub-package by direction?

- `dto/request/` — all inbound DTOs
- `dto/response/` — all outbound DTOs
- Future: `dto/event/` — Kafka event payloads (Order service)
- Visual separation at file tree

Identity-service bhi yahi pattern follow karti.

---

## Part F — How validation gets invoked (MT10 preview)

**Manual trigger nahi karna.** Controller mein `@Valid` automatic activation:

```java
@PostMapping
public ProductResponse create(@Valid @RequestBody CreateProductRequest req) { ... }
                              ↑
                              @Valid triggers validation on the DTO
```

Spring flow:
1. Request body deserialize → `CreateProductRequest` object
2. `@Valid` sees annotations → runs validation
3. Fail → `MethodArgumentNotValidException` → `GlobalExceptionHandler` → 400 response with `fieldErrors`
4. Pass → controller method body executes

### Skipped validation types

- **`@Validated` on method params** — for `@PathVariable`/`@RequestParam` (handled by `ConstraintViolationException`)
- **Cross-field validation** — custom annotations like `@ValidPriceRange(min, max)` (advanced)
- **Groups** — `@Valid(groups = Create.class)` for different validation per use case (over-engineering for now)

---

## Part G — DTO design decisions NOT encoded (future)

- **No `@JsonProperty`** — custom field names via `@JsonProperty("product_id")` — not needed; Jackson uses field name. Change strategy globally via `spring.jackson.property-naming-strategy=SNAKE_CASE` later if needed.
- **No `@JsonInclude(NON_NULL)`** — null fields serialize as `null` currently. Omit nulls globally via `spring.jackson.default-property-inclusion=NON_NULL`.
- **No versioned DTOs** — `CreateProductRequestV1` + `V2` for breaking API changes. Handle via content negotiation or URL paths when needed.
- **No builder on records** — records don't support Lombok `@Builder` natively. Workaround: `@RecordBuilder` from third-party lib, or sealed-class wrapping. Rarely needed for simple DTOs.

---

## Quick revision checklist

- [ ] Two DTOs per operation: Request (inbound, validated) + Response (outbound, no validation)
- [ ] Records (not classes) — immutable, no boilerplate
- [ ] `dto/request/` + `dto/response/` sub-packages by direction
- [ ] `@NotBlank` for user strings (not `@NotNull` or `@NotEmpty`)
- [ ] `@NotNull @Positive` for money BigDecimal (not `@Min(1)`)
- [ ] `@Size(max=N)` matches DB column lengths — fail-fast before DB
- [ ] Custom validation messages — user-friendly + i18n-ready
- [ ] NO `id` in request DTOs (server-assigned)
- [ ] NO timestamps in request DTOs (auditing handles)
- [ ] NO validation annotations on response DTOs
- [ ] `jakarta.validation.constraints.*` imports (Boot 3.x)
- [ ] `@Valid` on `@RequestBody` triggers validation (MT10 wiring)

---

## Source session

- Session date: 2026-11-28
- MT: product-service MT8 (DTOs)
- Files built: `product-service/src/main/java/com/commerce/catalog/product/dto/request/CreateProductRequest.java`, `dto/response/ProductResponse.java`
- Related MASTER_PLAN entry: Phase 2, MT8 ✅
- Related revision notes: [MT5 common layer](MT5_common_layer.md), [MT6 ProductEntity](MT6_product_entity.md), [MT7 ProductRepository](MT7_product_repository.md)
