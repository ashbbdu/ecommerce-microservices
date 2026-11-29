# MT4 — Flyway V1 Migration (products table)

> **Covers:** product-service MT4 (Flyway deps + V1 migration for `products` table).
> **Concepts:** DB migration tooling, versioned migrations, schema ownership, `flyway_schema_history`, checksum immutability, MySQL schema design (DECIMAL for money, DATETIME(6) for timestamps, utf8mb4 charset, named constraints).
> **Prerequisite:** MT3 (BaseEntity + DataSource config).
> **Follow-up:** MT5 (common/ layer — exceptions + DTOs + GlobalExceptionHandler).

---

## Part A — Problem: "schema auto-gen" anti-pattern

Default `ddl-auto` options:

```properties
spring.jpa.hibernate.ddl-auto=update   # ❌ anti-pattern in prod
```

Hibernate khud entities se schema infer karke columns/tables add kar deta hai. **Lagta hai smart, actually dangerous:**

| Problem | Example |
|---|---|
| **One-way street** — add kar sakta hai, drop nahi | `@Column` remove kiya → column DB mein orphan rehti hai forever |
| **Order non-deterministic** — Hibernate internal order ke hisaab | Team ka alag dev run kare → thoda alag schema. CI vs prod divergence |
| **No rollback** — kya change hua kab, record nahi | "Last Tuesday jo deploy fail hua, kaun si schema change se?" — pata nahi |
| **No audit trail** — compliance fail (SOX, PCI-DSS, HIPAA) | Regulators reject |
| **No pre-deploy visibility** — ALTER TABLE boot time surprise | 2GB table pe `ADD COLUMN` → 2-hour lock during Monday deploy |

**Solution:** versioned migrations — schema changes ko code jaisa treat karo (files, version control, PR review).

```
db/migration/
├── V1__create_products_table.sql        ← initial
├── V2__add_sku_column.sql                ← Dec 15
├── V3__add_index_on_price.sql            ← Jan 3
└── V4__rename_category_to_category_id.sql ← Feb 10
```

**Immutable once applied.** Industry tools: Flyway (hum use kar rahe), Liquibase (XML/YAML-based alternative).

---

## Part B — Flyway workflow (boot sequence)

```
./mvnw spring-boot:run
    ↓
Spring Boot boot sequence
    ↓
DataSource ready (HikariPool connected to MySQL)
    ↓
🏁 FLYWAY STARTS (BEFORE Hibernate schema validation)
    ↓
    1. DB mein `flyway_schema_history` table dhundho
    2. Agar nahi hai, create karo
    3. classpath:db/migration/ scan karo → saari V__*.sql list bana
    4. flyway_schema_history se "already applied" migrations compare
    5. Jo nayi hain, un ko version order mein execute karo
    6. Har successful run ke baad schema_history mein entry add karo
    ↓
🏁 FLYWAY DONE
    ↓
Hibernate schema validation (ddl-auto=validate)
    ↓
Entities check karo DB tables ke against
    ↓
App ready
```

### `flyway_schema_history` — Flyway ka source of truth

```
+---------------+------+-----------------------+--------+--------------+---------+-------------------+--------+---------+
| installed_rank| ver  | description           | type   | script       | checksum| installed_on      | success|exec_time|
+---------------+------+-----------------------+--------+--------------+---------+-------------------+--------+---------+
|             1 | 1    | create products table | SQL    | V1__create...| -234423 | 2026-11-27 23:00  |   1    |   45    |
|             2 | 2    | add sku column        | SQL    | V2__add_sku..| 789234  | 2026-12-15 10:30  |   1    |   12    |
+---------------+------+-----------------------+--------+--------------+---------+-------------------+--------+---------+
```

- **`version`** — V1, V2, V3 … ordering
- **`checksum`** — file content hash. Edit karoge applied migration ko → checksum mismatch → boot fail (immutability enforcement)
- **`success`** — pass/fail status
- **`installed_on`** — audit timestamp

### Migration naming convention

```
V<version>__<description>.sql
   ↑        ↑
   |        └── do underscores (NOT one — single underscore = silent skip)
   └── number ya dotted (1, 2, 1.1, 2.0.5)
```

### Teen types of migrations

| Prefix | Name | Use case |
|---|---|---|
| **`V`** | Versioned | DDL/DML changes — runs once, tracked (99% of usage) |
| **`R`** | Repeatable | Views, stored procs — re-runs when file content changes |
| **`U`** | Undo | Rollback scripts (paid Flyway feature; usually ignored) |

### Immutability rule

> **Jab migration production mein run ho chuki, us file ko kabhi touch nahi karna. Correction chahiye → naya V file banao.**

**Wrong:**
```
V1__create_products_table.sql   ← pehle name UNIQUE tha
# edit kar diya, UNIQUE hata di
```

Prod mein Flyway chalega → checksum mismatch → **boot fail**:
```
Migration checksum mismatch for migration version 1
-> Applied to database : -234423
-> Resolved locally    : 998123
```

**Right:**
```
V1__create_products_table.sql   ← unchanged
V2__drop_unique_constraint_on_name.sql   ← naya file
```

### Interview framing

> *"Flyway versioned DB migration tool hai jo schema changes ko SQL files ke form mein version-control karta hai. Boot time pe `flyway_schema_history` table check karta hai, pending migrations version order mein apply karta hai, aur checksum validate karta hai applied migrations ki immutability enforce karne ke liye. Hibernate `ddl-auto=update` ke contrast mein: Flyway deterministic, rollback-capable, audit-trailed, aur team-friendly hai — SOX/PCI compliance aur production safety ke liye industry standard."*

---

## Part C — Flyway vs Hibernate — schema ownership question

**Single source of truth principle.** Do choices:

| Option | Schema owner | Entity writer's job | Verdict |
|---|---|---|---|
| A: Hibernate owns (`ddl-auto=update/create`) | Hibernate reads entities, infers schema | Just write entities | ❌ Prod anti-pattern |
| B: **Flyway owns, Hibernate validates** (`ddl-auto=validate` + Flyway) | SQL files (explicit) | Write entities + corresponding V file | ✅ Industry standard |

### Our setup (Option B)

```properties
spring.jpa.hibernate.ddl-auto=validate   ← Hibernate validates only
spring.flyway.enabled=true               ← Flyway handles schema
spring.flyway.locations=classpath:db/migration
```

### Workflow for schema evolution

**Adding a column:**
1. Entity file mein field add karo (`@Column private String sku;`)
2. Naya migration banao: `V2__add_sku_column_to_products.sql` — `ALTER TABLE products ADD COLUMN sku VARCHAR(100);`
3. Boot → Flyway apply → Hibernate validate → match ✅

### Mismatch scenarios

- Entity field hai, migration file nahi → Hibernate validate fail: "column sku not found in products"
- Migration file hai, entity mein field nahi → Hibernate validate pass by default (extra DB column tolerated), orphan column rahegi

### Interview framing

> *"Schema ownership single source of truth principle hai: either migrations (Flyway/Liquibase) OR Hibernate `ddl-auto`, never both. Production apps mein Flyway hamesha winner: version-controlled SQL files, deterministic order, immutable (checksum-enforced), auditable, team-reviewable. Hibernate `validate` mode safety net banta hai — 'mere entities aur DB schema sync mein hain?' Boot time pe fail-fast karta hai agar mismatch ho, isliye prod mein schema drift ki detection easy."*

---

## Part D — Products table design decisions

### Columns

| Column | Type | Nullable | Why |
|---|---|---|---|
| `id` | `BIGINT` | NO (PK, auto-inc) | Matches `BaseEntity.id` (`Long`) + IDENTITY strategy |
| `name` | `VARCHAR(255)` | NO | Product name |
| `description` | `TEXT` | YES | Long free-form; nullable |
| `price` | `DECIMAL(10,2)` | NO | **Money — see D1** |
| `category` | `VARCHAR(100)` | NO | Product category |
| `created_at` | `DATETIME(6)` | NO | Audit timestamp, Instant-mapped |
| `updated_at` | `DATETIME(6)` | NO | Audit timestamp, Instant-mapped |

### D1: `DECIMAL(10,2)` for money — NEVER `FLOAT`/`DOUBLE`

```sql
-- Floating point classic:
SELECT 0.1 + 0.2;
-- Result: 0.30000000000000004
```

**Money calculations floating point mein precision lose karte hain.** Classic bug: invoice totals mismatch by 1 paisa. Fintech + e-commerce mein career-ending disaster (literally — Mt. Gox-style losses).

**Correct:**
- DB: `DECIMAL(precision, scale)` → `DECIMAL(10, 2)` max value `99,999,999.99`
- Java: `BigDecimal` (NOT `double`)

**Interview framing:**
> *"Money ke liye kabhi `float`/`double` use nahi karna — binary floating point IEEE 754 decimal fractions represent nahi kar sakta exactly. DB mein `DECIMAL(precision, scale)` use karo, Java mein `BigDecimal`. Precision choose karo business domain ke hisaab se — e-commerce prices ke liye `DECIMAL(10,2)` typical. Big-ticket (real estate, luxury) ke liye `DECIMAL(15,2)`."*

### D2: `DATETIME(6)` for timestamps

- `DATETIME` default precision **seconds only**
- `DATETIME(6)` → **microseconds** (6 digits after decimal)
- Java `Instant` nanoseconds precision rakhta hai — MySQL max 6 digits (microseconds) support karta hai
- **Must match** — agar DB `DATETIME` (no fractional), Hibernate `Instant` save karega aur microseconds truncate ho jayenge **silently**

**Interview framing:**
> *"`DATETIME(6)` MySQL mein microsecond precision deta hai, Java `Instant`/`LocalDateTime` ke saath lossless compatible. Plain `DATETIME` sirf second-precision — `Instant` save karoge toh fractional seconds truncate ho jayenge silently. Audit timestamps, event timestamps, distributed systems mein microsecond precision critical hai race condition debugging ke liye."*

### D3: `UNIQUE` on `name` — business decision

Humne rakha: `uk_products_name UNIQUE (name)`.

Trade-off:
- **With UNIQUE:** single-seller model — "do products same name nahi ho sakte." Simple.
- **Without UNIQUE:** marketplace model — multiple sellers, same product name possible. Needs `seller_id` + composite uniqueness.

Current MVP single-seller. Future multi-seller aaye → V-something mein drop constraint via new migration.

### D4: Index on `category`

```sql
INDEX idx_products_category (category)
```

Common query:
```sql
SELECT * FROM products WHERE category = 'electronics';
```

- Without index: full table scan (slow at 100K+ rows)
- With B-tree index: O(log n) lookup

**Trade-off:** indexes storage + write slowdown (every INSERT/UPDATE updates index). For read-heavy catalog, worth it.

### D5: Character set — `utf8mb4` + `unicode_ci`

```sql
) ENGINE = InnoDB
  DEFAULT CHARACTER SET utf8mb4
  COLLATE = utf8mb4_unicode_ci;
```

- **`utf8mb4`** — full Unicode including emojis (4-byte chars). **Never** MySQL's `utf8` (misleading — only 3 bytes, no emoji support).
- **`utf8mb4_unicode_ci`** — case-insensitive collation (CI), Unicode-aware comparisons.
- Products mein "iPhone 📱" ya international names ("日本茶") store karne ke liye must-have.

**Interview framing:**
> *"MySQL ka `utf8` legacy typo hai — only 3 bytes per character, emoji aur rare Unicode chars support nahi karta. `utf8mb4` real UTF-8 hai (up to 4 bytes). Prod databases hamesha `utf8mb4` use karni chahiye. Collation `unicode_ci` case-insensitive Unicode-aware comparisons deta hai — 'iPhone' ya 'iphone' search mein match ho jaate hain."*

### D6: Named constraints

```sql
CONSTRAINT pk_products PRIMARY KEY (id),
CONSTRAINT uk_products_name UNIQUE (name),
INDEX idx_products_category (category)
```

Naming convention:
- `pk_<table>` — primary key
- `uk_<table>_<column>` — unique key
- `fk_<table>_<referenced>` — foreign key
- `idx_<table>_<column>` — regular index

Named constraints debugging mein helpful. MySQL error messages constraint names show karti hain:
```
Duplicate entry 'iPhone 15' for key 'uk_products_name'
```

### D7: Engine — `InnoDB`

MySQL 8+ default. Transactional, foreign-key-aware, row-level locking. Explicit specify karna optional but recommended for self-documenting migration file.

---

## Part E — `spring.flyway.enabled` + `spring.flyway.locations` — technically redundant

Dono properties Spring Boot defaults hain:
- `spring.flyway.enabled=true` (default)
- `spring.flyway.locations=classpath:db/migration` (default)

**Phir bhi explicit likhte hain — 3 reasons:**

### E1: Explicit intent documentation
Future developer config file padhega → turant samajh ki "yeh team intentionally Flyway use kar rahi hai." Self-documenting codebase.

### E2: Future-proofing against default changes
Spring Boot versions mein defaults flip ho sakte (jaise `spring.jpa.open-in-view` ne kiya). Explicit property **protects behavior** across upgrades.

### E3: Override surface
Base mein explicit → per-profile override cleanly ho sakta:
```properties
# application-test.properties
spring.flyway.enabled=false         # tests skip migrations, use @Sql
```

### Interview framing

> *"Spring Boot config mein 'explicit over implicit' principle follow karte hain for critical infrastructure. `spring.flyway.enabled=true` aur `spring.flyway.locations=classpath:db/migration` dono defaults hain, par explicit writing teen benefits deti hai: self-documenting code, default-change protection, override surface. Defensive config design — critical infra ke liye defaults pe mat chhodo, document karo."*

---

## Part F — Folder structure convention: `db/migration/` (NEVER reverse)

**Right:**
```
src/main/resources/
└── db/
    └── migration/
        └── V1__*.sql
```

**Wrong:**
```
src/main/resources/
└── migration/        ← reversed
    └── db/
        └── V1__*.sql
```

**Why right:** matches `classpath:db/migration` property, matches Spring Boot + Flyway + identity-service convention, matches 100% of tutorials.

**Mental model:** "`db/` ke andar `migration/`, future mein `db/seeds/` + `db/rollback/` bhi aa sakte."

---

## Part G — Checksum mismatch: production recovery paths

Development mein DB drop simplest hai. Production mein **never**:

1. **Revert content** — V1 file ko exactly original content pe wapas
2. **`flyway repair`** — admin command, force checksum update in history:
   ```bash
   ./mvnw flyway:repair
   ```
   **Use with extreme caution** — this lies to Flyway about what was applied. Audit trail toot jata hai.
3. **New V2 migration** — if intent is additive, V1 ko original rakho, V2 banao with ALTER TABLE

### Interview framing

> *"Flyway checksum validation migration immutability enforce karta hai — applied migration ka file content change hone pe fail-fast karta hai production safety ke liye. Recovery options: revert content, `flyway repair` admin command (DB history ki checksums ko force-update, use with extreme caution), ya new Vn migration banao additive changes ke liye. Dev mein DB drop acceptable; production mein never — always forward-only migrations."*

---

## Quick revision checklist

- [ ] `ddl-auto=update` prod anti-pattern (one-way, non-deterministic, no audit)
- [ ] Flyway = versioned migrations (V__), code-like treatment
- [ ] `flyway_schema_history` = source of truth in DB (version, checksum, success, timestamp)
- [ ] File naming: `V<num>__<desc>.sql` — DO underscores (single = silent skip)
- [ ] 3 migration types: V (versioned), R (repeatable), U (undo, paid)
- [ ] Immutability rule: applied migration ko never edit → checksum mismatch → boot fail
- [ ] Schema ownership: Flyway (code-first) OR Hibernate (`ddl-auto`), NEVER both
- [ ] Our setup: `ddl-auto=validate` + `spring.flyway.enabled=true`
- [ ] `DECIMAL(precision,scale)` for money — NEVER `float`/`double`
- [ ] `DATETIME(6)` for timestamps — microsecond precision for `Instant`
- [ ] `utf8mb4` + `utf8mb4_unicode_ci` — never MySQL's legacy `utf8`
- [ ] Named constraints (`pk_`, `uk_`, `fk_`, `idx_`) for debuggability
- [ ] Folder convention: `src/main/resources/db/migration/` (NEVER reverse)
- [ ] Production recovery from checksum mismatch: never `flyway repair` casually; prefer new migrations
- [ ] Dev `flyway-core` + `flyway-mysql` dono deps zaroori (Flyway 9+ for MySQL 8+)

---

## Source session

- Session date: 2026-11-27 (with earlier teach on 2026-11-26)
- MT: product-service MT4 (Flyway V1 migration)
- Files built: `product-service/pom.xml` (flyway-core + flyway-mysql added), `application.properties` (flyway enabled + locations), `src/main/resources/db/migration/V1__create_products_table.sql`
- Related MASTER_PLAN entry: Phase 1, MT4 ✅
- Related revision notes: [MT1 scaffolding](MT1_project_scaffolding.md), [MT2 config layering](MT2_config_layering.md), [MT3 base entity + auditing](MT3_base_entity_and_auditing.md)
