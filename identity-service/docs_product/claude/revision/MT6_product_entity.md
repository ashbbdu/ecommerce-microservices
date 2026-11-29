# MT6 — ProductEntity

> **Covers:** product-service MT6 (first concrete JPA entity extending BaseEntity).
> **Concepts:** `@Entity` + `@Table`, package-by-feature structure, column mapping (`@Column` attributes: name/nullable/length/precision/scale/columnDefinition), `BigDecimal` for money, `TEXT` columns via columnDefinition, Lombok constructor access modifiers with `@Builder`, entity immutability discipline.
> **Prerequisite:** MT3 (BaseEntity), MT4 (Flyway V1 migration).
> **Follow-up:** MT7 (ProductRepository).

---

## Part A — Three-layer entity mental model

```
┌─────────────────────────────┐
│  HTTP layer                  │  ← DTOs (CreateProductRequest, ProductResponse)
└──────────────┬───────────────┘
               │ mapper
┌──────────────▼───────────────┐
│  Business layer              │  ← Service (ProductService)
└──────────────┬───────────────┘
               │
┌──────────────▼───────────────┐
│  Persistence layer           │  ← Entity (ProductEntity) ↔ DB table
└──────────────────────────────┘
```

**Entity = DB row ka Java mirror.** ORM-managed by Hibernate. DTOs API boundary pe. Service orchestrates.

---

## Part B — `@Entity` + `@Table`

### `@Entity` — "Hibernate manage kare"

```java
@Entity
public class ProductEntity extends BaseEntity { ... }
```

JPA ko bolta: "yeh class ek database table ko map karti hai." Hibernate boot time pe scan karta hai `@Entity` classes ko, persistence context mein register karta hai.

### `@Table(name = "products")` — "DB table ka explicit naam"

```java
@Entity
@Table(name = "products")
public class ProductEntity extends BaseEntity { ... }
```

### Why explicit `@Table`

Default: Hibernate class name se table name infer karta — `ProductEntity` → `product_entity` ya `productentity` depending on naming strategy.

**Flyway `V1` migration ne `products` table banayi** (plural, idiomatic). Default inference unreliable across Hibernate versions aur naming strategies. **Explicit `@Table(name = "products")` guarantee karta.**

**Rules:**
- Entity singular (`ProductEntity`)
- Table plural (`products`)
- `ddl-auto=validate` strict match karega — unaligned naming = boot fail

### Interview framing
> *"Entity-to-table naming industry convention: entity class singular, table plural. Explicit `@Table(name=...)` reliability guarantee karti hai `ddl-auto=validate` ke saath — Hibernate's default naming strategy version-dependent hai, aur Spring Boot 3's `SpringPhysicalNamingStrategy` CamelCase to snake_case convert karta hai differently from older versions. Explicit annotation = zero surprise."*

---

## Part C — Column mappings (per-column rationale)

### `name` — VARCHAR with UNIQUE constraint

```java
@Column(name = "name", nullable = false, length = 255, unique = true)
private String name;
```

- `name = "name"` — DB column naam explicit (even same as field)
- `nullable = false` — Hibernate NOT NULL enforcement; validate time mein mismatch pe fail
- `length = 255` — matches VARCHAR(255); Hibernate default is 255 par explicit protects portability
- `unique = true` — **advisory** annotation for Hibernate (used in schema generation); actual uniqueness enforced by DB's `uk_products_name` constraint

### `description` — TEXT (nullable)

```java
@Column(name = "description", columnDefinition = "TEXT")
private String description;
```

**Key difference from `name`:**
- `columnDefinition = "TEXT"` — Hibernate ko batao yeh VARCHAR nahi, TEXT hai
- Without this: Hibernate `VARCHAR(255)` assume karega validate time pe → schema mismatch → boot fail with "found column 'description' with type varchar but expected text"
- No `nullable = false` — nullable allowed (default nullable)
- No `length` — TEXT type ke saath meaningless

**Alternative annotations for large text:**
- `@Lob` — for CLOB/BLOB types (true LOBs)
- `columnDefinition = "TEXT"` — explicit TEXT (MySQL-specific; up to 64KB)
- `columnDefinition = "MEDIUMTEXT"` — for ~16MB
- `columnDefinition = "LONGTEXT"` — for ~4GB

TEXT `@Lob` ke bina sufficient — `columnDefinition` explicit bata deta hai.

### `price` — BigDecimal with precision/scale

```java
@Column(name = "price", nullable = false, precision = 10, scale = 2)
private BigDecimal price;
```

- **`BigDecimal`** — NEVER `double`/`float` for money (IEEE 754 precision loss — "0.1 + 0.2 = 0.30000000000000004" classic bug)
- `precision = 10` — total digits before + after decimal
- `scale = 2` — digits after decimal point
- Together: `DECIMAL(10, 2)` max value **99,999,999.99**
- Hibernate uses precision/scale to validate schema aur generate correct DDL

### `category` — VARCHAR, standard

```java
@Column(name = "category", nullable = false, length = 100)
private String category;
```

Same pattern as `name`, no UNIQUE.

---

## Part D — `@Column` attributes cheatsheet

| Attribute | Purpose | When to use |
|---|---|---|
| `name` | DB column name | **Always** — explicit > inferred |
| `nullable` | NOT NULL enforcement | When field never null |
| `length` | VARCHAR length | For strings (default 255) |
| `precision` | Total digits | For BigDecimal/numeric types |
| `scale` | Decimal places | For BigDecimal |
| `unique` | UNIQUE constraint (advisory) | Rarely — DB constraint handles |
| `updatable` | Include in UPDATE statements | `false` for immutable fields |
| `insertable` | Include in INSERT statements | `false` for computed/DB-generated |
| `columnDefinition` | Raw SQL type | When Java → SQL mapping ambiguous (TEXT, JSON, etc.) |

---

## Part E — Lombok constructor annotations (interview-worthy pattern)

### `@Getter` — auto-generate getters

```java
@Getter
public class ProductEntity extends BaseEntity {
    private String name;
    // ...
}
```

Generates `getName()`, `getDescription()`, etc. Inherited `getId()`, `getCreatedAt()`, `getUpdatedAt()` come from BaseEntity's own `@Getter`.

### Why NO `@Setter` — immutability discipline

**Anti-pattern:**
```java
@Entity
@Getter
@Setter   // ❌ allows product.setPrice(new BigDecimal("-100"))
public class ProductEntity { ... }
```

Business invariants toot jaate — "price always positive" guarantee lose. Anyone can mutate anywhere.

**Better pattern (future):** business-aware mutators
```java
public void updatePrice(BigDecimal newPrice) {
    if (newPrice == null || newPrice.signum() <= 0) {
        throw new IllegalArgumentException("Price must be positive");
    }
    this.price = newPrice;
}
```

### `@NoArgsConstructor(access = AccessLevel.PROTECTED)` — JPA requirement

```java
@NoArgsConstructor(access = AccessLevel.PROTECTED)
```

- **JPA spec mandate:** every entity needs no-args constructor. Hibernate reflection se instantiate karti hai, phir fields populate karti hai.
- **PROTECTED access** — Hibernate can (via reflection), subclasses can, random code can't accidentally `new ProductEntity()` leaving invalid state.

**Access level comparison:**
| Level | Hibernate access | Subclass access | Outside package access |
|---|---|---|---|
| `PUBLIC` | ✅ | ✅ | ✅ (leaks invalid state) |
| `PROTECTED` | ✅ | ✅ | ❌ (controlled) |
| `PRIVATE` | ✅ (reflection) | ❌ | ❌ (most strict) |

### `@AllArgsConstructor(access = AccessLevel.PRIVATE)` — for `@Builder`

```java
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class ProductEntity { ... }
```

Why PRIVATE here:
- `@Builder` generates inner class — has access to private members
- External code **must use builder**, not raw constructor
- Most locked-down form of construction

### `@Builder` — fluent construction

```java
ProductEntity product = ProductEntity.builder()
    .name("iPhone 15")
    .description("Latest model")
    .price(new BigDecimal("99999.00"))
    .category("electronics")
    .build();
```

Advantages:
- **Named parameters** — `price` clearly identified at call site
- **Avoids constructor explosion** — N optional fields, no N overloads
- **Partial construction** — only set fields you care about

### Interview framing
> *"Entity constructor access modifiers encapsulation ke design decision hain. `@AllArgsConstructor(access = PRIVATE)` + `@Builder` pattern mandate karta hai construction via builder — raw constructor call outside class not allowed. `@NoArgsConstructor(PROTECTED)` JPA spec compliance deta hai while blocking casual instantiation. Result: entity construction single idiomatic path through builder, immutability discipline reinforced through `@Getter`-only (no `@Setter`)."*

---

## Part F — Package-by-feature structure

```
com.commerce.catalog/
├── CatalogServiceApplication.java
├── common/                    ← cross-cutting concerns
│   ├── BaseEntity.java
│   ├── exception/
│   ├── dto/response/
│   └── advice/
└── product/                   ← feature slice
    ├── ProductEntity.java       ← MT6
    ├── ProductRepository.java   ← MT7
    ├── ProductService.java      ← MT9
    ├── ProductServiceImpl.java  ← MT9
    ├── ProductMapper.java       ← MT9
    ├── ProductController.java   ← MT10
    └── dto/
        ├── request/
        │   └── CreateProductRequest.java  ← MT8
        └── response/
            └── ProductResponse.java        ← MT8
```

### Package-by-feature vs package-by-layer

**Package-by-feature** (our choice):
```
product/
├── Product*.java (entity, repo, service, controller, DTOs)
```
All product-related code **one package**. Clear ownership boundary.

**Package-by-layer** (anti-pattern for larger apps):
```
entity/
├── Product.java, User.java, Order.java
service/
├── ProductService.java, UserService.java
controller/
├── ProductController.java
```
Flat, but feature logic scattered. Hard to find "all product stuff."

### Why package-by-feature

1. **High cohesion** — related code together
2. **Package-private visibility** possible — `ProductService` can be package-private, not exposed outside
3. **Easier refactoring** — extract whole feature to microservice later (literally move one folder)
4. **Testing clarity** — package-level integration tests
5. **Matches DDD bounded context** idea

### Interview framing
> *"Package-by-feature (vertical slicing) industry-preferred hai package-by-layer (horizontal slicing) over, especially for microservices. Benefits: high cohesion (related code co-located), package-private visibility for internal implementation details, easier refactoring (move feature folder to extract service), matches DDD bounded context mental model. Identity-service bhi same pattern follow karti (`user/`, `security/`, `refresh/` packages)."*

---

## Part G — Final structure

```java
package com.commerce.catalog.product;

import com.commerce.catalog.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "products")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductEntity extends BaseEntity {

    @Column(name = "name", nullable = false, length = 255, unique = true)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "category", nullable = false, length = 100)
    private String category;
}
```

### What's intentionally missing

- **No `@Setter`** — immutability
- **No validation annotations** (`@NotBlank`, `@Positive`) — those belong on **DTOs** (MT8), not entities. Entity is persistence-focused; DTOs do input validation.
- **No equals/hashCode** — entity equality is tricky (id-based before/after persistence); skip unless needed
- **No relationships** — `@ManyToOne` etc. when we add Order/Cart (future services)

### What validates automatically

When app boots with `ddl-auto=validate`:
```
ProductEntity schema ─ validates against ─→ products table schema
    ↓ if mismatch
Hibernate throws "column X not found" / "type mismatch"
    ↓ app refuses to boot — fail-fast
```

**Boot clean = entity ↔ migration aligned. ✅**

---

## Part H — Entity design decisions NOT in our file (future enhancements)

- **Soft delete** — `@SQLDelete` annotation, `deleted_at` column → `UPDATE ... SET deleted_at = NOW()` instead of DELETE
- **Optimistic locking** — `@Version` long field for concurrent updates (Inventory service will have)
- **Auditing user** — `@CreatedBy` / `@LastModifiedBy` fields (Security context mein user lookup)
- **Natural key** — `sku` field with `@NaturalId` annotation
- **Index hints** — `@Table(indexes = @Index(name = "idx_...", columnList = "..."))` — Flyway already handled via `idx_products_category`
- **Business methods** — `updatePrice(BigDecimal)` with validation, state machines for order status

---

## Quick revision checklist

- [ ] `@Entity` + `@Table(name = "products")` — explicit table name (plural, matches V1 migration)
- [ ] `extends BaseEntity` — inherits id/createdAt/updatedAt + auditing
- [ ] `@Getter` from Lombok — no manual getters
- [ ] **NO `@Setter`** — immutability discipline
- [ ] `@NoArgsConstructor(PROTECTED)` — JPA compliance + controlled access
- [ ] `@AllArgsConstructor(PRIVATE) + @Builder` — builder-only external construction
- [ ] `@Column(name=...)` always explicit (even same as field)
- [ ] `BigDecimal` for money, NEVER `double`/`float`
- [ ] `precision + scale` on BigDecimal `@Column` for DECIMAL(p,s)
- [ ] `columnDefinition = "TEXT"` for large text (Hibernate defaults to VARCHAR(255))
- [ ] `jakarta.persistence.*` imports (Spring Boot 3.x), not `javax.*`
- [ ] Package-by-feature: `com.commerce.catalog.product` (not generic `entity/`)

---

## Source session

- Session date: 2026-11-28
- MT: product-service MT6 (ProductEntity)
- Files built: `product-service/src/main/java/com/commerce/catalog/product/ProductEntity.java`
- Related MASTER_PLAN entry: Phase 2, MT6 ✅
- Related revision notes: [MT3 base entity + auditing](MT3_base_entity_and_auditing.md), [MT4 Flyway v1](MT4_flyway_v1_migration.md), [MT5 common layer](MT5_common_layer.md)
