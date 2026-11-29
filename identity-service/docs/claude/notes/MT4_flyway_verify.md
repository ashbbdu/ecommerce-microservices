# MT4 — Flyway migration verify + DB reset

## One-line summary
Verified `V1__create_users_table.sql` runs cleanly against a fresh DB. Flyway tracks each migration in `flyway_schema_history` with a checksum. Edits post-apply fail boot — migrations are append-only.

---

## Why Flyway (not `ddl-auto=update`)

| | Flyway | `ddl-auto=update` |
|---|---|---|
| Schema source of truth | SQL files, versioned | Hibernate guesses |
| History + audit | ✅ `flyway_schema_history` | ❌ None |
| Data migrations | ✅ (any SQL) | ❌ |
| Column renames | ✅ (manual) | ❌ (would delete + recreate = data loss) |
| Multi-env parity | ✅ (checksum-enforced) | ❌ (drift silent) |

---

## Pair with `ddl-auto=validate`

| `ddl-auto` | Who owns schema | Our choice? |
|---|---|---|
| `none` | Flyway only | ❌ Hibernate can't catch entity/schema drift |
| **`validate`** | **Flyway owns, Hibernate verifies** | ✅ **This.** Fails boot on drift. |
| `update` | Hibernate quietly modifies | ❌ Fights Flyway; drift silent |
| `create` / `create-drop` | Hibernate rebuilds | ❌ Loses data; never for prod |

Hibernate reads every `@Entity` on boot and compares against the DB. Mismatch → `SchemaManagementException` → fail-fast.

---

## Naming convention

`V<version>__<description>.sql`

- `V` = Versioned (runs once, in order)
- `R` = Repeatable (runs when checksum changes — views, procedures)
- `U` = Undo (Flyway Teams only)
- `__` = double underscore (mandatory separator)
- Version: `1`, `1.0`, `20261019_1430` (int or timestamp)
- Description: human-readable; no semantic meaning to Flyway

---

## `flyway_schema_history` table

Columns you'll query:
- `version` — the "1" in `V1__…`
- `description` — human-readable name
- `script` — full filename
- `checksum` — hash of file at apply-time
- `installed_on` — timestamp
- `success` — 1/0

```sql
SELECT installed_rank, version, description, script, checksum, success, execution_time
FROM flyway_schema_history;
```

---

## Checksum immutability (iron rule)

**Once a migration has been applied anywhere, NEVER edit the file.** Write `V2__fix_X.sql` instead.

Why: Flyway hashes file at apply-time, stores it. Next boot recomputes and compares. Mismatch → boot fails with:
```
Migration checksum mismatch for migration version 1
```

Escape hatch: `./mvnw flyway:repair` updates stored checksums. **Only safe if the old version ran only on YOUR dev DB.** If any shared env ran old version → stuck → use new migration.

---

## V1 migration — defensible details

```sql
CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE=InnoDB
```

| Choice | Reason |
|---|---|
| `BIGINT AUTO_INCREMENT` | Matches `Long` + `GenerationType.IDENTITY` |
| `password_hash VARCHAR(255)` | BCrypt output ~60 chars; 255 = algo-upgrade headroom |
| `DATETIME(6)` | Microsecond precision matches `Instant` |
| `enabled BOOLEAN NOT NULL DEFAULT FALSE` | New users disabled by default; admin approves (MT18) |
| **Named constraints** (`pk_users`, `uk_users_email`) | Prod incident: `violation on uk_users_email` is 10× more useful than `violation on constraint_abc123` |
| `ENGINE=InnoDB` | Explicit transactional engine (vs. MyISAM) |

---

## Interview Q&A

**Q: Why Flyway and not `ddl-auto=update`?**
**A:** Reproducibility, safety, history. Every schema change is a versioned SQL file. Checksum immutability prevents post-hoc edits from drifting environments apart. `update` is Hibernate guessing — loses data on column renames, can't do data migrations, silently fights Flyway if both are enabled.

**Q: What happens if a teammate edits a migration after it's applied in staging?**
**A:** Next boot recomputes the file's checksum, compares to the stored one, refuses to start: `Migration checksum mismatch for version N`. The fix is a new `V(N+1)__fix_X.sql`, never editing the existing file.

**Q: Why pair Flyway with `ddl-auto=validate`?**
**A:** Flyway owns the schema; Hibernate verifies entities match on boot. Fail-fast on drift — a dev adds a field to `UserEntity` without a migration → `mvn spring-boot:run` dies with `SchemaManagementException` naming the column. Safety net against silent entity/schema divergence.

---

## Gotchas
- Single underscore (`V1_create_users_table.sql`) → Flyway silently ignores. Must be double.
- `flyway:clean` is **disabled by default in SB 3.x** (`spring.flyway.clean-disabled=true`) — the one Flyway command that drops everything. Keep disabled in prod configs.
- `flyway-mysql` is a separate dependency since Flyway 9+ — don't forget it alongside `flyway-core`.

---

## Commands

```bash
# Reset DB and let Flyway re-apply
mysql -u root -p
> DROP DATABASE IF EXISTS identity;
> CREATE DATABASE identity CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
> exit

mvn spring-boot:run    # Flyway runs V1 on first boot

# Inspect history
mysql -u root -p identity
> SELECT * FROM flyway_schema_history;
```
