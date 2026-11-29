# Identity-v2 MT4 — Flyway V1 Migration (users table)

> **Covers:** identity-v2 MT4 (Flyway deps + enable + V1 migration for users table).
> **Rebuild-specific:** replay of catalog MT4 with `users` table (identity-specific schema).
> **Catalog reference:** [product-service MT4 note](../../../../identity-service/docs_product/claude/revision/MT4_flyway_v1_migration.md) for full depth on versioned migrations, `flyway_schema_history`, checksum immutability, schema ownership principle.
> **Follow-up:** MT5 (common/ layer — exceptions + DTOs + GlobalExceptionHandler).

---

## Why this MT exists (big picture)

MT3 set up `ddl-auto=validate` — Hibernate validates schema but doesn't create. MT4 fills the gap: Flyway creates `users` table so MT6 `UserEntity` can validate successfully.

**MT4 is the foundation for Phase 2 (users + auth).**

- Without `users` table → UserEntity can't validate → MT6 boot fail
- Without Flyway → either hand-create DB (fragile, non-reproducible) OR use `ddl-auto=update` (anti-pattern)
- Flyway chosen = versioned, immutable, audit-trailed, team-friendly

---

## Concept recap (full depth: catalog MT4)

### Flyway boot workflow
1. DataSource ready
2. Flyway starts (before Hibernate validation)
3. Checks/creates `flyway_schema_history` table
4. Scans `classpath:db/migration/` for `V__*.sql`
5. Compares applied vs available
6. Applies pending in version order
7. Records each in history
8. Hibernate validates entity ↔ schema

### `flyway_schema_history` tracking
Stores `version | description | script | checksum | success | installed_on | exec_time`. Checksum enforces immutability — edited applied file = boot fail.

### V__ naming
```
V<version>__<desc>.sql     ← double underscore mandatory
```
3 types: V (versioned, once), R (repeatable), U (undo, paid).

### Immutability rule
Applied file edit = checksum mismatch = boot fail. Correction = **new V file**, never edit old.

### Schema ownership
Flyway OR Hibernate `ddl-auto`, never both. Ours: Flyway owns, Hibernate `validate` safety net.

### Folder convention `db/migration/`
NOT reverse `migration/db/`. Spring Boot default scans `classpath:db/migration`.

### Immutability recovery in prod
- Revert content (if purpose was additive, undo it + add V2)
- `flyway repair` admin command (lies to history — use with caution, breaks audit trail)
- New `Vn` migration (forward-only — production-safe pattern)

---

## Users table — column-by-column design

### Why these 9 columns specifically

Identity service manages **authentication** (login) + **authorization** (role) + **registration flow** (approval). Minimal columns to support these without over-engineering:

| Column | Type | Purpose |
|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT` | Surrogate PK; matches `BaseEntity.id (Long)` + `IDENTITY` strategy |
| `email` | `VARCHAR(100) NOT NULL UNIQUE` | Login identifier; business invariant "one account per email" |
| `password_hash` | `VARCHAR(255) NOT NULL` | BCrypt hash (60 chars); buffer for future Argon2/scrypt (max ~100) |
| `first_name` | `VARCHAR(100) NOT NULL` | Display + personalization; separate for i18n |
| `last_name` | `VARCHAR(100) NOT NULL` | Same |
| `role` | `VARCHAR(20) NOT NULL` | Enum stored as string (USER/ADMIN); refactor-safe |
| `enabled` | `BOOLEAN NOT NULL DEFAULT FALSE` | Admin-approval pattern: register → disabled → admin enables → login |
| `created_at` | `DATETIME(6) NOT NULL` | Audit timestamp; microsecond precision for `Instant` |
| `updated_at` | `DATETIME(6) NOT NULL` | Audit timestamp |

### Why VARCHAR(100) for email (not 255)

- Real emails rarely exceed 50-60 chars
- RFC 5321 max is 254 chars, practical max ~100
- Storage efficiency at scale (1M users × 155 bytes saved = ~150MB)
- VARCHAR dynamic length — only actual string stored + 1-2 bytes overhead, but index size + row count efficiency favor shorter

### Why VARCHAR(255) for password_hash

- BCrypt output = 60 chars (algorithm version `$2b$` + cost + salt + hash)
- Argon2 output ~97 chars
- scrypt ~90 chars
- **255 = future-proof** buffer without schema migration when upgrading algorithms

**Interview framing:**
> *"`password_hash` field (never `password`) self-documents intent. VARCHAR(255) industry buffer convention — BCrypt current 60 chars, future Argon2/scrypt variants <100. Schema changes for security upgrades expensive at prod scale — pre-sizing avoids migration windows."*

### Why first/last split (not full_name)

- i18n friendly: Western = "First Last", Asian = "Last First", single-name cultures = first only, last empty
- Personalization: greeting "Hi, First!" > "Hi, First Last!"
- Search: "find users with last_name = 'Sharma'" direct query
- `full_name` single field forces string parsing (locale-dependent, unreliable)

**Industry note:** modern systems increasingly use `given_name` + `family_name` (W3C Internationalization pattern); legacy sticks with `first_name`/`last_name`. Both valid.

### Why role as VARCHAR(20) STRING (not INT or ENUM)

**STRING over INT:**
- Self-documenting (`'ADMIN'` in query output > `1`)
- Refactor-safe — adding/reordering enum constants doesn't shift meanings (INT `1` = ADMIN today, if enum reordered `1` could become MODERATOR tomorrow)
- Database-agnostic

**STRING over MySQL ENUM:**
- ENUM constants tied to DB schema (changing enum = ALTER TABLE)
- Java/Hibernate `@Enumerated(EnumType.STRING)` + VARCHAR cleaner mapping
- Portability: switching DBs easy

**VARCHAR(20)** — current values `USER`, `ADMIN` fit; future `MODERATOR`, `SUPPORT` also fit. Short enough to prevent arbitrary values.

**Interview framing:**
> *"Enums ko DB mein VARCHAR as STRING store karo (`@Enumerated(EnumType.STRING)`), never INT (`EnumType.ORDINAL` default — anti-pattern because enum reordering invisibly corrupts data). MySQL ENUM type bhi avoid — tightly couples application enum to DB schema. Application-side enum + DB VARCHAR = cleanest decoupling."*

### Why `enabled BOOLEAN DEFAULT FALSE`

- Business pattern: self-registration + admin approval before login allowed
- `DEFAULT FALSE` — new accounts disabled by default (fail-safe)
- Alternative: `DEFAULT TRUE` + email verification flow (self-service)
- Current identity model chose admin-approval; MT28+ could add verification layer

### Why DATETIME(6) for timestamps

- `DATETIME` default = seconds only
- `DATETIME(6)` = 6 digits after decimal = **microsecond precision**
- Java `Instant` has nanoseconds (9 digits); MySQL max 6
- Without `(6)`: `Instant` → DB silently truncates fractional seconds → audit timestamp loss

### Named constraints

```sql
CONSTRAINT pk_users PRIMARY KEY (id),
CONSTRAINT uk_users_email UNIQUE (email)
```

Pattern:
- `pk_<table>` — primary key
- `uk_<table>_<column>` — unique
- `fk_<table>_<referenced>` — foreign key
- `idx_<table>_<column>` — regular index

Named constraints = debuggability. MySQL error on dup:
```
Duplicate entry 'ash@example.com' for key 'uk_users_email'
```
Named = turant pata which constraint hit. Unnamed = cryptic Hibernate-generated name like `UK8h2skkwbx2zdxh85jhh3n6mp`.

### InnoDB + utf8mb4

- **InnoDB** — MySQL 8 default, transactional, FK-aware, row-level locking
- **utf8mb4** — real UTF-8 (4-byte), supports emojis + full Unicode
- **utf8mb4_unicode_ci** — case-insensitive comparisons (email search case-blind by convention)

NEVER MySQL's `utf8` (legacy 3-byte, broken unicode).

---

## Why NOT included (deliberate omissions)

- **No `last_login_at`** — audit column; add V2 if required
- **No `email_verified_at`** — our model uses admin-approval via `enabled`
- **No `phone_number`** — out of MVP scope; could be V2
- **No soft-delete `deleted_at`** — GDPR/soft-delete = future
- **No index on `role`** — "all ADMINs" query rare; add if needed
- **No index on `enabled`** — "all enabled users" rare; add if needed
- **No `failed_login_count`** — rate limit comes MT29

**Principle:** YAGNI (You Aren't Gonna Need It). Start minimal, expand via V2+ as actual requirements emerge.

---

## Final file content

### `src/main/resources/db/migration/V1__create_users_table.sql`

```sql
CREATE TABLE users (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    email         VARCHAR(100)  NOT NULL,
    password_hash VARCHAR(255)  NOT NULL,
    first_name    VARCHAR(100)  NOT NULL,
    last_name     VARCHAR(100)  NOT NULL,
    role          VARCHAR(20)   NOT NULL,
    enabled       BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at    DATETIME(6)   NOT NULL,
    updated_at    DATETIME(6)   NOT NULL,

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB
  DEFAULT CHARACTER SET utf8mb4
  COLLATE = utf8mb4_unicode_ci;
```

---

## Common pitfalls (interview + personal)

### Pitfall 1: Single underscore `V1_create_...`
Flyway silently skips. Must be **double** underscore.

### Pitfall 2: `flyway-mysql` dep missing
`Unsupported Database: MySQL 8.x` error. Flyway 9+ requires MySQL module explicitly.

### Pitfall 3: Reversed folder `migration/db/`
Path literal: Flyway scans `classpath:db/migration` by default. Reverse → not found.

### Pitfall 4: `VARCHAR` for password_hash without buffer
Setting VARCHAR(60) = exact BCrypt size → algorithm upgrade requires migration.

### Pitfall 5: `role` as INT
`EnumType.ORDINAL` anti-pattern — enum reorder silently corrupts stored data.

### Pitfall 6: MySQL ENUM type for role
Tightly couples schema to Java enum; changes require ALTER TABLE.

### Pitfall 7: Plain `DATETIME` (no `(6)`)
`Instant` serialization silently loses microseconds.

### Pitfall 8: MySQL `utf8` (legacy)
3-byte max, broken for emojis + rare Unicode. Always `utf8mb4`.

### Pitfall 9: Editing applied V1 file
Checksum mismatch → boot fail. Forward-only principle: new V2 for corrections.

### Pitfall 10: Hardcoded `DEFAULT TRUE` for enabled
Bypass admin approval → security risk. `DEFAULT FALSE` = fail-safe.

---

## Done criteria (met)

- [x] Flyway deps (core + mysql) in pom
- [x] Base properties enable Flyway + locations
- [x] V1 file at correct path with double underscore
- [x] 9 columns correctly typed
- [x] Named constraints
- [x] utf8mb4 + InnoDB
- [x] Boot: Flyway validated + applied V1
- [x] Test passes

---

## Source session

- Session date: 2026-11-28
- MT: identity-service-v2 MT4 (Flyway V1 users table)
- Files built: `pom.xml` (Flyway deps), `application.properties` (Flyway enable), `src/main/resources/db/migration/V1__create_users_table.sql`
- Related MASTER_PLAN entry: Phase 1, MT4 ✅
- Reference: catalog MT4 revision note (full concept depth)
