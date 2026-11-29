# MT3 — BaseEntity + JPA Auditing

> **Covers:** product-service MT3 (JPA dep + DataSource config + `@EnableJpaAuditing` + `BaseEntity` with Spring Data auditing).
> **Concepts:** `@MappedSuperclass`, entity inheritance patterns, JPA auditing (Spring Data vs Hibernate paths), `Instant` vs `LocalDateTime`, MySQL 8 JDBC driver defaults, "match team conventions" principle.
> **Prerequisite:** MT1 (scaffolding) + MT2 (config layering).
> **Follow-up:** MT4 (Flyway V1 migration).

---

## Part A — Entity inheritance ke teen patterns

JPA mein multiple entities ke beech code share karne ke 3 primary mechanisms hain.

### A.1 `@MappedSuperclass` (JO HUM USE KAR RAHE HAIN)

```java
@MappedSuperclass
public abstract class BaseEntity {
    @Id @GeneratedValue private Long id;
    @CreatedDate private Instant createdAt;
    @LastModifiedDate private Instant updatedAt;
}
```

**Behavior:**
- Parent class **khud entity nahi hai** — database mein uska apna table nahi banega
- Child classes `extends BaseEntity` karti hain → child table mein parent ki saari columns copy ho jaati hain
- Matlab: har child entity ka apna table, parent ki fields replicated

**Visual:**
```
Product extends BaseEntity  →  products: id, created_at, updated_at, name, price, ...
User extends BaseEntity     →  users:    id, created_at, updated_at, email, password, ...
```

**Use case:** Code DRY karna — har entity mein `id/createdAt/updatedAt` mat likho, inherit kar lo. **Zero relational cost** — alag tables, no joins required.

**Yahi hum use kar rahe hain.**

### A.2 `@Inheritance(strategy = SINGLE_TABLE)` — table-per-hierarchy

```java
@Entity
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "payment_type")
public abstract class Payment { ... }

@Entity @DiscriminatorValue("CARD")
public class CardPayment extends Payment { ... }

@Entity @DiscriminatorValue("UPI")
public class UpiPayment extends Payment { ... }
```

**Behavior:** Ek hi table `payment`, discriminator column batata hai kaunsi row kaunsi child type ki hai.

**Use case:** Polymorphic queries — `List<Payment>` with mixed types. Interview: "polymorphic associations ke liye best."

**Downside:** Ek child ka column dusri child ki row mein `NULL` padta hai.

### A.3 `@Inheritance(strategy = JOINED)` — table-per-subclass

Parent ke columns parent table mein, child ke extra columns child table mein. Query pe JOIN.

**Trade-off:** Normalized schema, par queries slower (JOINs).

### A.4 `@Inheritance(strategy = TABLE_PER_CLASS)` — table-per-concrete-class

Har child ka alag table with parent columns duplicated. Rarely used.

### Compare

| Pattern | Table layout | Polymorphic query? | NULL columns? | Our use case? |
|---|---|---|---|---|
| `@MappedSuperclass` | Each child has own table with parent columns | **No** (parent not entity) | No | ✅ **DRY only, no polymorphism** |
| `SINGLE_TABLE` | One table for all subclasses | Yes, fast | Yes | Subtypes of same concept |
| `JOINED` | Parent + child tables, JOIN on query | Yes, slower | No | Normalized but JOIN-heavy |
| `TABLE_PER_CLASS` | Fully independent tables | Yes, UNION | No | Rare |

### Interview framing

> *"`@MappedSuperclass` entity inheritance nahi hai — it's structural reuse. Parent class entity nahi hoti, uska table nahi banta, uspar queries nahi kar sakte (`em.find(BaseEntity.class, id)` wrong). Bas common columns ko child entities mein inherit karate hain — DRY. Jab actual polymorphism chahiye (e.g., `List<Payment>` with mixed types), `@Inheritance` strategies use karte hain."*

---

## Part B — `@MappedSuperclass` vs `@Embeddable` (interview Q)

`@Embeddable` composition hai, inheritance nahi:

```java
@Embeddable
public class Auditable {
    private Instant createdAt;
    private Instant updatedAt;
}

@Entity
public class Product {
    @Id private Long id;
    @Embedded private Auditable auditable;
    private String name;
}
```

| | `@MappedSuperclass` | `@Embeddable` |
|---|---|---|
| Relationship | IS-A (inheritance) | HAS-A (composition) |
| Access | `product.getId()` | `product.getAuditable().getCreatedAt()` |
| Polymorphism | Partial (field reuse) | None |
| Multiple instances per entity | 1 (one parent) | Many |

**Use `@MappedSuperclass` when:** Parent represents entity semantics (id, timestamps). Child IS a specialization.

**Use `@Embeddable` when:** Value type without own identity (e.g., `Address`, `Money`). Composition.

**For BaseEntity (id + timestamps), `@MappedSuperclass` idiomatic.**

---

## Part C — JPA Auditing: Spring Data path vs Hibernate path

**Important:** Do alag frameworks, do alag mechanisms. Mix mat karo — pick one.

### Path 1: Spring Data JPA Auditing (OUR CHOSEN PATH)

```java
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {
    @CreatedDate private Instant createdAt;
    @LastModifiedDate private Instant updatedAt;
}

// Main class:
@EnableJpaAuditing
public class CatalogServiceApplication { ... }
```

**Requires:**
- `@EnableJpaAuditing` somewhere (main class / config class)
- `@EntityListeners(AuditingEntityListener.class)` on entity (or `@MappedSuperclass`)

**Advantages:**
- `@CreatedBy` / `@LastModifiedBy` fields supported (user tracking via `AuditorAware<T>` bean)
- Consistent API across timestamps + user fields
- Framework-aware — plays nicely with Spring Data repositories, transactions, security context

**Internals:**
```
Entity.save() called
    ↓ Hibernate fires @PrePersist / @PreUpdate lifecycle callback
AuditingEntityListener triggered
    ↓ delegates to
AuditingHandler (registered by @EnableJpaAuditing)
    ↓ uses reflection to find @CreatedDate / @LastModifiedDate fields
Sets them with Instant.now()
    ↓
Hibernate executes INSERT / UPDATE with populated values
```

### Path 2: Hibernate Auditing (ALTERNATIVE — not our choice)

```java
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@MappedSuperclass
public abstract class BaseEntity {
    @CreationTimestamp private Instant createdAt;
    @UpdateTimestamp private Instant updatedAt;
}

// No @EnableJpaAuditing needed. No @EntityListeners needed.
```

**Advantages:**
- Simpler setup (no `@EnableJpaAuditing`)
- Hibernate-native, lightweight
- Can use DB-side `NOW()` via `@CurrentTimestamp` instead of JVM time

**Disadvantages:**
- No `@CreatedBy` / `@LastModifiedBy` equivalents (user tracking)
- Hibernate-coupled — won't work in other JPA providers

### Why we chose Spring Data path

Identity-service already uses Spring Data auditing → consistency. Audit trail requirements (kis user ne modify kiya) baad mein aayenge (`@CreatedBy` / `@LastModifiedBy` with security context) — Spring Data path is extensible for this. Interview-friendly: "Spring Data micro-services mein idiomatic hai."

### Common bug: mixing paths

```java
@CreationTimestamp                  ← Hibernate's annotation
private Instant createdAt;

@LastModifiedDate                   ← Spring Data's annotation
private Instant updatedAt;
```

**Result:**
- `createdAt` Hibernate ne set kiya ✅
- `updatedAt` Spring Data listener se aayega — **par agar `@EnableJpaAuditing` missing hai, null rahega** → NOT NULL constraint violation

**Lesson:** Ek file mein ek framework. Imports consistent rakho.

### Interview framing

> *"Hibernate aur Spring Data dono timestamp auto-population provide karte hain, par alag philosophies se. Hibernate direct SQL-level population karta hai — fast, no Spring context required. Spring Data audit listener use karta hai — user tracking (`@CreatedBy`) support karta hai aur consistent API across timestamps + user fields deta hai. Micro-services mein jahan audit trail chahiye, Spring Data path idiomatic. Dono mix karna anti-pattern — mental model confused ho jata hai."*

---

## Part D — `@EnableJpaAuditing` vs `@EntityListeners` — dono zaroori

### `@EnableJpaAuditing` (main class pe)
**Global switch ON.** Spring ko bolta hai "auditing feature activate karo poore app ke liye." Boot pe ek baar chalta hai — auditing infrastructure (`AuditingHandler` + listener wiring) context mein register.

Agar yeh nahi laga → saari auditing dead. `@CreatedDate`, `@LastModifiedDate` sab just decoration ban ke reh jaati hain.

**Scope:** App-wide. Ek baar lagao, sab entities ke liye kaam.

### `@EntityListeners(AuditingEntityListener.class)` (BaseEntity pe)
**Per-entity opt-in.** Is specific entity (aur uski child entities) ko bolta hai: "jab tum insert/update hoge, `AuditingEntityListener` ko callback bhejo."

**Scope:** Jis class pe laga, sirf usme. BaseEntity pe laga → saari child entities inherit karti hain.

### Combined

| Annotation | Scope | Kaam |
|---|---|---|
| `@EnableJpaAuditing` | App-wide, one-time | Infrastructure ON karo |
| `@EntityListeners(AuditingEntityListener.class)` | Per-entity | Is entity ko infrastructure se connect karo |

**Dono zaroori. Sirf ek lagao → kuch nahi hoga:**
- Sirf `@EnableJpaAuditing` → infra ON but koi entity subscribe nahi → NULL timestamps
- Sirf `@EntityListeners` → entity subscribe but infra OFF → listener trigger nahi → NULL timestamps

**Analogy:** `@EnableJpaAuditing` = ghar ka WiFi router on karna. `@EntityListeners` = device ko WiFi se connect karna. Dono chahiye signal ke liye.

### Common bug: `@EnableJpaAuditing` do jagah lagana

```java
@SpringBootApplication
@EnableJpaAuditing                   ← 1
public class CatalogServiceApplication { ... }

@SpringBootTest
@EnableJpaAuditing                   ← 2 — REDUNDANT, causes crash
public class CatalogServiceApplicationTests { ... }
```

**Error:**
```
BeanDefinitionOverrideException: Invalid bean definition with name 'jpaAuditingHandler'
```

**Why:** `@EnableJpaAuditing` internally `@Import(JpaAuditingRegistrar.class)` lagata hai. Registrar `jpaAuditingHandler` bean register karta hai. Do jagah → double registration → crash (default `allow-bean-definition-overriding=false`).

**Rule:** `@Enable*` annotations application mein **sirf ek jagah**. Test classes auto-inherit main class config via `@SpringBootTest` discovery.

### Interview framing

> *"`@Enable*` annotations application-global switches hote hain. Duplicate hone pe bean name collision hoti hai. Test classes `@SpringBootTest` ke through main configuration automatically inherit karti hain — isliye wahan `@Enable*` dobara lagana anti-pattern hai. Agar tests mein specific override chahiye, `@TestConfiguration` + `@Bean` methods use karte hain, naya `@Enable*` nahi lagate."*

---

## Part E — `Instant` vs `LocalDateTime` vs `ZonedDateTime`

Timestamp fields ke liye 3 options:

| Type | Represents | Timezone? | DB mapping |
|---|---|---|---|
| `LocalDateTime` | "2026-11-26 10:30:00" (no TZ info) | **No** | MySQL `DATETIME` |
| `Instant` | Point in time (epoch + nanos) | UTC implicit | MySQL `DATETIME(6)` ya `TIMESTAMP` |
| `ZonedDateTime` | Time + explicit TZ | **Yes** | MySQL `TIMESTAMP` with session TZ (messy) |

### Microservices mein `Instant` best

1. **Timezone-ambiguous data risk eliminated.** `LocalDateTime` "10:30 AM" IST ya UTC — pata nahi. Bug prone.
2. **Serialization clean** — `Instant` ISO-8601 `2026-11-26T10:30:00Z` serialize hota hai. Frontend/other services safely parse karte hain.
3. **Storage efficient** — ek number (millis since epoch). Comparison fast.
4. **Timezone conversion deferred to presentation layer** — jahan UI show karna hai, wahan convert karo.

### When to use what

| Field | Type |
|---|---|
| `createdAt`, `updatedAt`, `deletedAt` | `Instant` |
| `orderDeliveryDate` (specific calendar date, no time) | `LocalDate` |
| "User's preferred reminder time 9 AM their local" | `LocalTime` + `ZoneId` stored separately |
| Business event with timezone intent | `ZonedDateTime` (rare) |

### Interview framing

> *"Microservices mein timestamps ke liye `Instant` default rakho — UTC-implicit, timezone-unambiguous, ISO-8601 serialization. `LocalDateTime` sirf tab use karo jab timezone concept ki zaroorat hi nahi (e.g., 'daily report time 09:00' — jahan user ka local 9 AM matter karta hai). `ZonedDateTime` rarely in persistence — presentation layer tak defer karo."*

---

## Part F — `@GeneratedValue` strategies

```java
@Id
@GeneratedValue(strategy = GenerationType.IDENTITY)
private Long id;
```

Strategy options:

| Strategy | Mechanism | DB support | Pros | Cons |
|---|---|---|---|---|
| `IDENTITY` | DB auto-increment column | MySQL, SQL Server native | Simple, native DB feature | Can't batch INSERTs (need ID back after each) |
| `SEQUENCE` | DB sequence object | PostgreSQL, Oracle native | Batch INSERT friendly | MySQL supports but awkward |
| `TABLE` | Separate sequence table | Portable (any DB) | DB-agnostic | Slow (extra queries) |
| `AUTO` | JPA provider decides | Any | Flexible | Unpredictable — version-dependent behavior |
| `UUID` (Hibernate) | Generated UUID | Any | Distributed-system friendly, no sequence contention | Larger storage, slower index scans |

### Our choice: `IDENTITY`

Why:
- MySQL native support
- Identity-service bhi yahi use karta hai → consistency
- Simple (auto-increment column, `id BIGINT AUTO_INCREMENT PRIMARY KEY`)

### When NOT `IDENTITY`

- **Distributed systems** needing globally unique IDs → UUID
- **High-security** apps where sequential IDs leak record counts → UUID
- **Multi-master replication** where ID collisions can happen → UUID or application-generated

### Interview framing

> *"MySQL mein `IDENTITY` natural choice — auto-increment columns native. Downside: sequential IDs expose record counts ('attacker can enumerate users /api/users/1, /2, /3'). High-security apps UUIDs use karte hain. Distributed systems mein bhi UUIDs preferred — no sequence contention. `AUTO` avoid karo — provider-version-dependent behavior unpredictable."*

---

## Part G — `@Column` attributes ki importance

```java
@Column(name = "created_at", nullable = false, updatable = false)
@CreatedDate
private Instant createdAt;
```

### `name = "created_at"`
Column name explicitly. Hibernate default naming strategy camelCase → snake_case auto-convert karta hai, but **explicit `name` reliability ke liye**. Different Hibernate versions default behavior change karte rehte hain.

### `nullable = false`
DB NOT NULL constraint generate karega (schema generation) ya validate karega (`ddl-auto=validate`). **Combined with `@CreatedDate`** ensures no null creates.

### `updatable = false`
Hibernate kabhi is column ko UPDATE statement mein include nahi karega. Isliye `createdAt` once-set-forever.

**Interview framing:**
> *"`updatable = false` provides immutability via JPA-level guarantee — even if someone calls `setCreatedAt(...)` through reflection, UPDATE statement won't include that column. Combined with no `@Setter` from Lombok, we get defense-in-depth for timestamp immutability."*

---

## Part H — MySQL 8 JDBC driver defaults (important gotcha)

Modern MySQL JDBC driver (8.0.23+) has smart defaults. **Don't over-configure the URL.**

### Minimal URL (our choice)
```properties
spring.datasource.url=jdbc:mysql://localhost:3306/catalog
```

### What driver does automatically
- SSL negotiation (tries SSL, falls back gracefully)
- Server timezone detection
- `caching_sha2_password` auth plugin (MySQL 8 default) — works over SSL

### Common over-engineering (DON'T do)

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/catalog?useSSL=false&serverTimezone=UTC
```

**Why wrong:**
- `useSSL=false` **forces** plain connection → `caching_sha2_password` requires public key retrieval → `Public Key Retrieval is not allowed` error
- `serverTimezone=UTC` was needed pre-8.0.23 — current drivers auto-detect

### Fix if you already hit the error

Either:
1. **Remove `useSSL=false`** (best — let driver negotiate)
2. **Or add `allowPublicKeyRetrieval=true`** (works but less secure — public key fetched over plain)

### Lesson

> **Jab parallel codebase mein working example hai, copy that pattern first. Deviate tabhi karo jab specific reason ho.**

Identity-service minimal URL use karta hai aur chalta hai → catalog bhi minimal rakhe.

### Interview framing

> *"MySQL 8 driver SSL ko automatically negotiate karta hai. `useSSL=false` explicitly set karna anti-pattern hai modern driver mein — forces plain connection which breaks `caching_sha2_password` auth plugin's security guarantee. Don't disable SSL unless you have a specific reason; let the driver choose."*

---

## Part I — Hibernate dialect: don't over-specify

### Deprecated approach
```properties
spring.jpa.database-platform=org.hibernate.dialect.MySQL8Dialect
```

Hibernate 6.x log:
```
HHH90000026: MySQL8Dialect has been deprecated; use org.hibernate.dialect.MySQLDialect instead
```

### Modern approach — don't specify at all

Hibernate 6+ connection se MySQL version detect karta hai aur correct dialect choose karta hai. **Property hi mat likho.**

```properties
# No spring.jpa.database-platform line needed
```

### If you must specify explicitly
```properties
spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect
```

(No version number — `MySQLDialect` consolidates MySQL5Dialect, MySQL8Dialect, etc.)

### Interview framing

> *"Hibernate 6 version-specific dialects ko consolidate kar diya ek `MySQLDialect` mein jo connection metadata se server version detect karta hai. Explicit `database-platform` setting ab anti-pattern hai — auto-detection reliable hai, aur upgrade-friendly (MySQL version bump kiya → code touch nahi karna)."*

---

## Part J — `spring.jpa.open-in-view=false`

Default `open-in-view=true` is **anti-pattern for microservices**.

### OSIV (Open Session In View) kya hai

Hibernate session request ke poore duration ke liye open rahta hai — including view rendering phase after controller returns.

### Why anti-pattern

1. **Lazy loading bugs silently work** — view layer accidentally triggers lazy loads, developer doesn't realize.
2. **N+1 queries** slip through — session stays open across service/controller boundaries.
3. **Transaction boundaries blurred** — DB queries happen after transaction commits.
4. **Deadlock risk** in high-concurrency scenarios.

### Fix

```properties
spring.jpa.open-in-view=false
```

Isko **base `application.properties` mein daalo** — har environment mein same behavior chahiye.

### Interview framing

> *"OSIV anti-pattern hai prod services ke liye — Hibernate session boundary ko service/controller layer tak extend karta hai, jisse lazy loading bugs aur N+1 queries silently chalti rehti hain. Services clean tarike se design karni hain: all DB access service layer mein under explicit `@Transactional` boundaries, controller sirf DTOs pass karta hai. `spring.jpa.open-in-view=false` explicitly disable karo. Spring Boot team ki own documentation bhi isko warn karti hai by default log mein."*

---

## Part K — `ddl-auto` strategies

```properties
spring.jpa.hibernate.ddl-auto=validate
```

Options:

| Value | Behavior | Use case |
|---|---|---|
| `none` | Hibernate schema ignore | Rare — no schema interaction |
| `validate` | Compare entities vs DB, fail on mismatch | ✅ **Production + Flyway** |
| `update` | Add missing columns/tables | Dev prototyping only; dangerous in prod |
| `create` | Drop + create on startup | Test fixtures only (data loss) |
| `create-drop` | Create on startup, drop on shutdown | Unit test isolation |

### Our choice: `validate`

Why: **schema ownership single source of truth hai — either Hibernate OR Flyway, never both.** Hum Flyway choose karte hain (MT4) production-grade migrations ke liye. Hibernate ko sirf "double-check" role deta hai: "mere entities DB ke schema se match karte hain na?"

### Interview framing

> *"`ddl-auto` schema ownership question hai: Hibernate schema evolve kare ya migration tool? Production-grade apps mein Flyway/Liquibase hi schema own karte hain — version-controlled migrations, rollback support, audit trail. Hibernate ko `validate` mode mein rakhte hain — entities aur DB schema sync mein hain ya nahi, yeh check karta hai startup pe. `update`/`create` production mein never — data loss / schema drift risks."*

---

## Quick revision checklist

- [ ] `@MappedSuperclass` = structural reuse (DRY), NOT polymorphism
- [ ] Alternatives: `@Inheritance(SINGLE_TABLE/JOINED/TABLE_PER_CLASS)` for polymorphism; `@Embeddable` for composition
- [ ] JPA auditing 2 paths: Spring Data (`@CreatedDate` + `@EnableJpaAuditing` + `@EntityListeners`) OR Hibernate (`@CreationTimestamp`, no annotations needed). **Don't mix.**
- [ ] `@EnableJpaAuditing` only ONE place in app (main class). `@EntityListeners` per-entity (on BaseEntity).
- [ ] `@EnableJpaAuditing` on test class = duplicate bean error. Test inherits main class config.
- [ ] `Instant` for timestamps (UTC-implicit, ISO-8601 serialization, microservices-friendly)
- [ ] `IDENTITY` for MySQL auto-increment; UUIDs for distributed/high-security
- [ ] `@Column(updatable=false)` on `createdAt` for immutability
- [ ] Minimal JDBC URL — don't add `useSSL=false` or `serverTimezone` with modern driver
- [ ] No `spring.jpa.database-platform` with Hibernate 6+ — auto-detects
- [ ] `spring.jpa.open-in-view=false` in base properties (anti-pattern disabled)
- [ ] `ddl-auto=validate` when Flyway owns schema; `update`/`create` never in prod
- [ ] Rule: match team conventions (identity-service pattern), don't invent

---

## Source session

- Session date: 2026-11-26
- MT: product-service MT3 (BaseEntity + JPA auditing)
- Files built: `product-service/pom.xml` (JPA + MySQL driver added), `application.properties` (open-in-view=false), `application-dev.properties` (DataSource config), `application-prod.properties` (env-var placeholders), `CatalogServiceApplication.java` (`@EnableJpaAuditing`), `common/BaseEntity.java`
- Related MASTER_PLAN entry: Phase 1, MT3 ✅
- Related revision notes: [MT1 scaffolding](MT1_project_scaffolding.md), [MT2 config layering](MT2_config_layering.md)
