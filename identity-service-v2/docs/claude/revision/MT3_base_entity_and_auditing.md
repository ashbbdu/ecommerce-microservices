# Identity-v2 MT3 — BaseEntity + JPA Auditing + DataSource

> **Covers:** identity-v2 MT3 (JPA dep + MySQL driver + DataSource config + `@EnableJpaAuditing` + `BaseEntity`).
> **Rebuild-specific:** replay of catalog MT3; DB name `identity_v2` (Option A, keep original DB untouched).
> **Catalog reference:** [product-service MT3 note](../../../../identity-service/docs_product/claude/revision/MT3_base_entity_and_auditing.md) for full depth on entity inheritance patterns, Spring Data vs Hibernate auditing, MySQL 8 driver defaults, OSIV.
> **Follow-up:** MT4 (Flyway V1 migration — `users` table).

---

## Why this MT exists

- MT1-2: Spring Boot skeleton + config (no DB)
- **MT3: adds "DB-aware" capability** — JPA, DataSource, auditing infrastructure, foundation entity
- MT4: Flyway will create `users` table matching upcoming UserEntity
- Without MT3, MT4 can't boot (needs JPA infra to validate schema)

**3 concepts tied together (atomic):**
- JPA dep → compiles BaseEntity annotations
- DataSource → Hibernate needs to connect to validate schema at boot
- BaseEntity → shared foundation (every entity needs id + timestamps)

---

## DB name choice: `identity_v2` (Option A)

**Why separate DB (`identity_v2`) over reusing original (`identity`)?**

- Original `identity` DB has Flyway history from Oct-Nov builds (users table, refresh_tokens table, flyway_schema_history populated)
- Reusing would cause checksum mismatches when we redo V1 (identical SQL but different Flyway tracking)
- Separate DB = zero risk, original intact, original service remains runnable for parallel reference

**Trade-off:** 2 DBs on local MySQL, slight storage overhead. Negligible.

---

## Concept recap (full depth: catalog MT3)

### 1. Entity inheritance — `@MappedSuperclass`
Parent not an entity, fields copied into child tables. DRY, no polymorphism.

Alternatives:
- `@Inheritance(SINGLE_TABLE/JOINED/TABLE_PER_CLASS)` — true polymorphism
- `@Embeddable` — composition (value types like `Money`, `Address`)

### 2. JPA auditing — Spring Data path (chosen)
- `@EnableJpaAuditing` global switch (main class)
- `@EntityListeners(AuditingEntityListener.class)` per-entity hook
- `@CreatedDate` + `@LastModifiedDate` fields
- Future: `@CreatedBy` + `@LastModifiedBy` for user tracking via `AuditorAware<T>`

Alternative: Hibernate `@CreationTimestamp`/`@UpdateTimestamp` — simpler but no user tracking. Don't mix.

### 3. `@EnableJpaAuditing` + `@EntityListeners` — pair pattern
- Only one → silent failure (NULL timestamps → NOT NULL violations)
- Both → infrastructure + subscription complete
- **Interview-worthy:** Spring-wide `@Enable*` + per-use annotation pair pattern (`@EnableAsync` + `@Async`, `@EnableCaching` + `@Cacheable`, `@EnableScheduling` + `@Scheduled`)

### 4. `Instant` for timestamps
UTC-implicit, ISO-8601 clean, timezone-unambiguous. Microservices default.

### 5. `@Column(updatable = false)` on createdAt
Immutability at JPA level — even reflection-set values won't appear in UPDATE statements. Defense-in-depth with no-`@Setter`.

### 6. MySQL 8 driver — minimal URL
Modern driver auto-negotiates SSL + timezone. **Don't add** `?useSSL=false` or `?serverTimezone=UTC` → breaks `caching_sha2_password` auth.

### 7. `ddl-auto=validate` (not update/create)
Hibernate schema check-only. Flyway owns schema changes (MT4).

### 8. Hibernate 6 dialect auto-detection
Don't set `spring.jpa.database-platform=MySQL8Dialect` → deprecated. Let Hibernate detect from connection metadata.

---

## Property-by-property (why each)

### `pom.xml` deps

**`spring-boot-starter-data-jpa`:**
Brings Hibernate (JPA impl) + Spring Data abstractions + JDBC starter. Compile-time needed for `@Entity`, `@MappedSuperclass`, `@Column`. Runtime needed for `EntityManagerFactory`, `JpaTransactionManager`, `DataSource` auto-config.

**`mysql-connector-j` with `runtime` scope:**
- Why `runtime`: your code doesn't import `com.mysql.cj.*` classes directly. `DriverManager.getConnection("jdbc:mysql://...")` loads driver by URL at runtime.
- `runtime` scope = jar included in fat jar, NOT on compile classpath
- Cleaner: your code can never accidentally depend on vendor-specific classes

### `application-dev.properties`

**`spring.datasource.url=jdbc:mysql://localhost:3306/identity_v2`:**
JDBC connection string. **Minimal — no `?useSSL=` or `?serverTimezone=`**. Modern driver defaults work; adding them breaks `caching_sha2_password` auth.

**`spring.datasource.username=root` / `password=...`:**
Dev credentials. Dev file hardcode acceptable (gitignore-protected if `.env` or team policy); prod uses env var placeholders.

**`spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver`:**
Explicit driver class. Spring auto-detects from URL usually, but explicit = zero ambiguity at boot.

**`spring.jpa.hibernate.ddl-auto=validate`:**
Hibernate validates entity schema against DB. Doesn't modify. Flyway owns schema changes.

### `application-prod.properties`

**`${DB_URL}`, `${DB_USERNAME}`, `${DB_PASSWORD}` placeholders:**
Spring resolves from env vars at runtime. Missing env var → startup fails with clear error (fail-fast, prevents silent wrong DB connection).

### `IdentityServiceApplication.java`

**`@EnableJpaAuditing`:**
Global switch for JPA auditing infrastructure. Without this: auditing listener registered (per-entity), but `AuditingHandler` bean missing → listener callback silently no-ops → `@CreatedDate` null → NOT NULL violation on first entity save.

### `BaseEntity.java`

**`@MappedSuperclass`:**
No table generated; fields copied into child entity tables. Chosen over `@Entity + @Inheritance` because catalog + identity need structural reuse, not polymorphic queries.

**`@EntityListeners(AuditingEntityListener.class)`:**
Attaches Spring Data auditing listener to any entity inheriting from BaseEntity. Listener fires on `@PrePersist`/`@PreUpdate` lifecycle events.

**`@Getter` from Lombok:**
Auto-generates `getId()`, `getCreatedAt()`, `getUpdatedAt()`. No `@Setter` — immutability discipline.

**`public abstract class`:**
- `abstract`: parent is never directly instantiated (only subclasses)
- `public`: visible from sibling subpackages (`com.commerce.identity.user.UserEntity`)

**`@Id @GeneratedValue(strategy = GenerationType.IDENTITY)`:**
- `@Id` — primary key marker (**mandatory** — Hibernate fails without)
- `IDENTITY` — MySQL auto-increment. Alternatives: `SEQUENCE` (PostgreSQL favorite), `UUID` (distributed systems), `AUTO` (avoid — unpredictable)

**`@Column(name = "created_at", nullable = false, updatable = false)`:**
- `name` explicit (DB snake_case convention, protects against Hibernate naming strategy changes)
- `nullable = false` — NOT NULL enforced
- `updatable = false` — Hibernate never includes this column in UPDATE statements; `createdAt` once-set-forever

**`@CreatedDate` from `org.springframework.data.annotation`:**
Spring Data marker — listener populates at insert time.

**NOT `@CreationTimestamp` from `org.hibernate.annotations`:**
Hibernate-native alternative. Mixing both frameworks = anti-pattern (catalog MT3 lesson).

**`@LastModifiedDate`:**
Spring Data marker — populated at insert + every update. Note: no `updatable=false` — must be mutable.

---

## Common pitfalls (interview + personal)

### Pitfall 1: `@Id` missing (catalog MT3 bug)
`@GeneratedValue` alone without `@Id` → Hibernate error on first `@Entity` extension.

### Pitfall 2: Mixing Hibernate + Spring Data auditing annotations
```java
@CreationTimestamp     // ❌ Hibernate
private Instant createdAt;

@LastModifiedDate      // Spring Data
private Instant updatedAt;
```
Inconsistent mental model + `@EnableJpaAuditing` affects only Spring Data side.

### Pitfall 3: `@EnableJpaAuditing` missing from main class
Compile passes, boot passes, first entity save fails with NOT NULL violation. Silent latent bomb.

### Pitfall 4: `@EnableJpaAuditing` duplicated on test class
Test class also having `@EnableJpaAuditing` → `BeanDefinitionOverrideException` on test boot (catalog MT3 learning).

### Pitfall 5: `?useSSL=false` in JDBC URL
MySQL 8 `caching_sha2_password` fails with "Public Key Retrieval is not allowed." Keep URL minimal.

### Pitfall 6: `spring.jpa.database-platform=MySQL8Dialect`
Deprecated in Hibernate 6. Let auto-detection work.

### Pitfall 7: `javax.persistence.*` imports (Spring Boot 3)
Spring Boot 3 uses `jakarta.*` namespace. Old examples trip on this.

### Pitfall 8: Password hardcoded in dev file + committed to git
Even dev credentials ideally via env var. Dev convenience trade-off — document explicitly.

---

## Done criteria (met)

- [x] `identity_v2` DB created in MySQL
- [x] pom has `spring-boot-starter-data-jpa` + `mysql-connector-j` (runtime)
- [x] `application-dev.properties` has DataSource config + `ddl-auto=validate`
- [x] `application-prod.properties` has `${DB_*}` placeholders
- [x] `IdentityServiceApplication` has `@EnableJpaAuditing` + import
- [x] `common/BaseEntity.java` with all annotations
- [x] `./mvnw test` → HikariPool connects + no errors

---

## Lessons learned (process)

### Latent `@EnableJpaAuditing` bug repeated from catalog
Both catalog MT3 + identity-v2 MT3 had `@EnableJpaAuditing` missing on main class initially. Pattern: pair annotations (`@EnableXxx` + `@Xxx`-per-use) ko ek saath remember karna chahiye — enable + consume. Mental model: "Spring infrastructure needs both the switch AND the subscriber."

---

## Source session

- Session date: 2026-11-28
- MT: identity-service-v2 MT3 (JPA + DataSource + BaseEntity)
- Files built: `pom.xml` (deps), `application-dev.properties` (DataSource), `application-prod.properties` (env placeholders), `IdentityServiceApplication.java` (`@EnableJpaAuditing`), `common/BaseEntity.java`
- Related MASTER_PLAN entry: Phase 1, MT3 ✅
- Reference: catalog MT3 revision note (full concept depth)
