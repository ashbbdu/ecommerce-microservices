# Order Service — Codebase Guide

> Living per-file documentation. Updated after every MT.

**Base package:** `com.commerce.order`
**Spring Boot:** 3.3.5 · **Java:** 21 · **Port:** 8083 · **DB:** `orders`
**Last updated:** 2026-12-18 (MT-O1 ✅ CLOSED, MT-O2 JWKS rebuild next)

---

## Table of Contents

1. [MT-O1 — Scaffolding (foundation)](#1-mt-o1--scaffolding-foundation)
2. _(MT-O2 onward sections appended here)_

---

## Current tree (2026-12-18, post-MT-O1)

```
order-service/
├── pom.xml                                     # Spring Boot 3.3.5, Java 21, 6 base deps
├── mvnw / mvnw.cmd / .mvn/
├── .env                                        # local env vars (gitignored)
├── .env.example                                # template (committed)
├── docs/claude/
│   ├── MASTER_PLAN.md                          # MT breakdown
│   ├── CODEBASE_GUIDE.md                       # THIS file
│   └── revision/                               # per-MT revision notes
└── src/
    ├── main/
    │   ├── java/com/commerce/order/
    │   │   ├── OrderServiceApplication.java    # @SpringBootApplication + @EnableJpaAuditing
    │   │   └── common/
    │   │       └── BaseEntity.java              # IDENTITY strategy, @CreatedDate / @LastModifiedDate
    │   └── resources/
    │       ├── application.properties           # port 8083, Flyway enabled, profile activation
    │       ├── application-dev.properties       # dev env var binding (password strict, URL/user defaulted)
    │       ├── application-prod.properties      # prod strict env vars (no defaults)
    │       └── db/migration/
    │           └── V1__create_orders_and_order_items.sql
    └── test/java/com/commerce/order/
        └── OrderServiceApplicationTests.java
```

---

## 1. MT-O1 — Scaffolding (foundation)

### pom.xml
**Role:** Maven project descriptor with Spring Boot 3.3.5 parent.

**Deps declared:**
- `spring-boot-starter-web` — REST
- `spring-boot-starter-validation` — Bean Validation
- `spring-boot-starter-data-jpa` — JPA + Hibernate
- `flyway-mysql` — Flyway migrations for MySQL
- `mysql-connector-j` (runtime) — MySQL driver
- `lombok` (optional) — boilerplate reduction
- `spring-boot-starter-test` (test) — test infrastructure

**MT-O2 will add:** spring-boot-starter-security + jjwt-api/impl/jackson + caffeine
**MT-O11 will add:** springdoc-openapi-starter-webmvc-ui

### OrderServiceApplication.java
**Role:** Spring Boot entry point. Annotated with `@SpringBootApplication` + `@EnableJpaAuditing` for @CreatedDate/@LastModifiedDate on BaseEntity.
**Main method:** Calls `SpringApplication.run()` which bootstraps the context.

### common/BaseEntity.java
**Role:** Abstract base for all @Entity classes. Provides `id` + audit timestamps.

**Fields:**
- `id: Long` — `@Id @GeneratedValue(strategy=IDENTITY)` — MySQL AUTO_INCREMENT
- `createdAt: Instant` — `@CreatedDate` auto-populated on insert, `nullable=false updatable=false`
- `updatedAt: Instant` — `@LastModifiedDate` auto-updated on every save, `nullable=false`

**Why `IDENTITY` not `SEQUENCE`:** MySQL doesn't have native SEQUENCE objects. IDENTITY uses AUTO_INCREMENT directly — faster, idiomatic.

**Why `@MappedSuperclass`:** Fields inherited into child entity tables, no separate `base_entity` table.

**Why `@EntityListeners(AuditingEntityListener.class)`:** Enables Spring Data JPA's auditing hooks (@CreatedDate, @LastModifiedDate). Requires `@EnableJpaAuditing` on main class.

### application.properties (base)
**Role:** Common config across all profiles.
- `spring.application.name=order-service`
- `server.port=8083`
- `spring.profiles.active=${SPRING_PROFILES_ACTIVE:dev}` — defaults to dev if env not set
- `spring.jpa.open-in-view=false` — disables OSIV (prevents LAZY surprises during serialization)
- `spring.flyway.enabled=true` + `locations=classpath:db/migration`

### application-dev.properties
**Role:** Dev-profile overrides.
- `logging.level.com.commerce.order=DEBUG` — verbose logs for your code only
- `logging.level.org.springframework.web=DEBUG`
- **URL/username defaulted** (safe): `${DB_URL:jdbc:mysql://localhost:3306/orders}` + `${DB_USERNAME:root}`
- **Password strict** (no default): `${DB_PASSWORD}` — must come from `.env` or env var
- `spring.jpa.hibernate.ddl-auto=validate` — fail if entity ↔ schema mismatch
- `spring.jpa.show-sql=true` — SQL in console

### application-prod.properties
**Role:** Prod-profile overrides.
- `logging.level.com.commerce.order=INFO` — less verbose
- **All strict env vars** — no defaults anywhere (fail-fast on missing config)
- `show-sql=false` — no SQL in prod logs (noise + potential secret leak)

### .env
**Role:** Local dev env vars (gitignored). Contains DB credentials.
**Keys:** `SPRING_PROFILES_ACTIVE`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`

### .env.example
**Role:** Committed template with placeholder values. New devs copy to `.env` and fill.

### db/migration/V1__create_orders_and_order_items.sql
**Role:** Initial schema — orders + order_items tables.

**Design decisions:**
- `orders.user_email VARCHAR(255)` — denormalized snapshot of user who placed order (from JWT subject). No cross-DB FK to identity.users.
- `orders.status VARCHAR(50)` — state machine states stored as strings (not ENUM — easier migration)
- `orders.total_amount DECIMAL(12,2)` — BigDecimal pricing, up to 10B with 2 decimals
- `order_items.product_id BIGINT` — reference to product-service product (no FK — cross-service)
- `order_items.product_name + unit_price` — denormalized snapshots preserving order history integrity
- `order_items.subtotal` — stored (not computed view) for simpler queries
- `fk_order_items_order ON DELETE CASCADE` — aggregate cascade (delete Order → items go)

**Indexes:**
- `idx_orders_user_email` — primary "my orders" query path
- `idx_orders_status` — admin status filter
- `idx_orders_created_at` — pagination sort key
- `idx_order_items_order_id` — batch loading parent lookup
- `idx_order_items_product_id` — reverse lookup "orders containing this product"

---

## Append conventions

When MT-O{N} completes:
1. Add a new section `## N+1. MT-O{N} — <title>` below
2. Per file: **Role**, **Why this MT**, **What breaks without it**
3. Update tree at top
4. Update TOC + last-updated date

---

## Reference

- **product-service CODEBASE_GUIDE:** `../../../product-service/docs/claude/CODEBASE_GUIDE.md` — mirror pattern source
- **identity-v2 CODEBASE_GUIDE:** `../../../identity-service-v2/docs/claude/CODEBASE_GUIDE.md`
