# Identity-v2 MT6 — UserEntity + Role enum

> **Covers:** identity-v2 MT6 (first business entity — `Role` enum + `UserEntity extends BaseEntity`).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/user/{UserEntity, Role}.java` — original pattern.
> **Follow-up:** MT7 (UserRepository — Spring Data JPA).

---

## Why this MT exists (big picture)

**Phase 2 begins — first business entity.** Infrastructure (Spring Boot, config, JPA, Flyway, BaseEntity, users table) is in place. Now Java side maps to the DB `users` table.

**Why 2 files (UserEntity + Role):**
- `Role.java` — type-safe enum for USER/ADMIN values
- `UserEntity.java` — table mapping + fields + Role usage

**Why `user/` subpackage (not `common/`):**
- Feature-sliced (identity convention) — all user-related code together
- Future files in this package: `UserRepository` (MT7), `UserService` (MT9), `UserController` (MT10), `UserMapper`, DTOs
- Mirrors original identity-service structure

---

## Entity design decisions — field-by-field

### `email` — login identifier

```java
@Column(name = "email", nullable = false, length = 100, unique = true)
private String email;
```

- **VARCHAR(100)** — matches Flyway V1; buffer for real-world emails (RFC max 254, practical < 100)
- **`nullable = false`** — login requires email
- **`unique = true`** — Hibernate advisory; actual uniqueness via DB `uk_users_email` constraint
- **Field name `email`** — standard, self-documenting

### `passwordHash` — security-conscious field name

```java
@Column(name = "password_hash", nullable = false, length = 255)
private String passwordHash;
```

- **Field name `passwordHash` NOT `password`** — critical. "Password" field misleads devs; "passwordHash" self-documents that raw password is never stored
- **VARCHAR(255)** — BCrypt output is 60 chars; 255 = buffer for future Argon2 (~97), scrypt (~90) upgrades without schema migration
- **`nullable = false`** — authentication requires hash

### `firstName` + `lastName` — i18n-friendly split

```java
@Column(name = "first_name", nullable = false, length = 100)
private String firstName;

@Column(name = "last_name", nullable = false, length = 100)
private String lastName;
```

- **Separate fields** — i18n friendly: Western = First Last, Asian = Last First, single-name cultures = first only
- **VARCHAR(100) each** — real names fit
- **`nullable = false`** — registration business rule

### `role` — enum stored as STRING

```java
@Enumerated(EnumType.STRING)
@Column(name = "role", nullable = false, length = 20)
private Role role;
```

- **`@Enumerated(EnumType.STRING)`** — CRITICAL. Stores as `'USER'`/`'ADMIN'` string in DB.
- **VARCHAR(20)** — current + future enum values fit
- **Why `STRING` not `ORDINAL`:** see SDE2 interview filter below

### `enabled` — admin-approval toggle

```java
@Setter
@Column(name = "enabled", nullable = false)
private boolean enabled;
```

- **primitive `boolean`** (not `Boolean` wrapper) — always definitive value, never null
- **`@Setter` field-level ONLY** — selective mutability; this field needs to be toggled during admin-approval flow
- **No DB default needed in entity** (`DEFAULT FALSE` is in Flyway V1 schema; entity just maps the column)

---

## `EnumType.STRING` vs `EnumType.ORDINAL` — SDE2 interview filter

### Default (DO NOT USE): ORDINAL

```java
@Enumerated  // defaults to ORDINAL
private Role role;
```

Stores enum **position** as INT:
- `USER` = 0, `ADMIN` = 1 (based on declaration order)
- **Anti-pattern:** reorder enum (`USER, ADMIN` → `ADMIN, USER`) → existing DB data silently corrupts (`0` now means `ADMIN`, was `USER`)
- Add new constant in middle → same corruption cascade

### Always prefer: STRING

```java
@Enumerated(EnumType.STRING)
private Role role;
```

Stores enum **name** as String:
- `USER` → `'USER'`, `ADMIN` → `'ADMIN'`
- Reorder/add enum constants → zero DB impact
- SQL queries self-documenting: `WHERE role = 'ADMIN'`
- DB-portable (no dependency on JVM-side ordinal positions)

### Why order doesn't matter with STRING

Original identity:
```java
public enum Role { USER, ADMIN }
```

Identity-v2:
```java
public enum Role { ADMIN, USER }
```

**Functionally identical** with `EnumType.STRING` — DB stores name, not position. Order purely stylistic choice.

### Interview framing

> *"`@Enumerated(EnumType.STRING)` mandatory hai production entities mein. Default `ORDINAL` enum position as INT store karta — any reorder/insertion silently corrupts stored data. `STRING` enum name store karta — refactor-safe, self-documenting in SQL, DB-portable. Storage overhead negligible (20 bytes vs 4). Industry rule: never default `@Enumerated` to ORDINAL; always explicit `STRING`. Same pattern applies to MySQL ENUM type — avoid because tightly couples application enum to DB schema; VARCHAR + application-side enum cleaner decoupling."*

---

## Lombok constructor access pattern (recap from MT3/catalog MT6)

```java
@Getter                                                    // all getters
@NoArgsConstructor(access = AccessLevel.PROTECTED)         // JPA requirement
@AllArgsConstructor(access = AccessLevel.PRIVATE)          // @Builder pair
@Builder                                                   // fluent construction
```

**Why `PROTECTED` on NoArgs:**
- JPA mandates no-args constructor (Hibernate reflection instantiates)
- `PUBLIC` → anyone can create empty-state `new UserEntity()` → invalid state
- `PROTECTED` → Hibernate + subclasses access, external code blocked

**Why `PRIVATE` on AllArgs:**
- `@Builder` needs internal all-args constructor
- `PRIVATE` → external code must use builder, no raw all-args instantiation
- Builder inner class has access even to private

**Why no class-level `@Setter`:**
- Entity immutability discipline — most fields shouldn't mutate
- `email`, `passwordHash`, `role` once-set-forever semantics
- Hibernate uses reflection, doesn't need setters

---

## Why `@Setter` on `enabled` only (user's great question)

**Builder ≠ Update.** Different lifecycle phases:

| | `@Builder` | `@Setter` |
|---|---|---|
| Phase | Construction (birth) | Mutation (life event) |
| Returns | New entity | void (in-place) |
| JPA | INSERT when saved | Dirty-tracked → UPDATE |
| Use case | First-time user creation | Admin toggles `enabled` on existing user |

### Concrete flow

**Create user (registration):**
```java
UserEntity newUser = UserEntity.builder()
    .email("ash@x.com")
    .passwordHash(bcryptHash)
    .firstName("Ash")
    .lastName("Srivastava")
    .role(Role.USER)
    .enabled(false)              // ← builder OK (creating NEW)
    .build();
userRepository.save(newUser);
// SQL: INSERT INTO users ...
```

**Admin approves user (3 days later):**
```java
UserEntity existing = userRepository.findById(42L).orElseThrow(...);  // LOAD managed entity
existing.setEnabled(true);                                            // MUTATE
// No save() needed — JPA dirty tracking auto-detects
// SQL: UPDATE users SET enabled=true, updated_at=NOW() WHERE id=42
```

### Why builder-based "update" is WRONG

```java
// ❌ ANTI-PATTERN
UserEntity updated = UserEntity.builder()
    .email(existing.getEmail())
    .passwordHash(existing.getPasswordHash())
    // ... copy every field ...
    .enabled(true)
    .build();
userRepository.save(updated);
```

4 problems:
1. **Field-by-field copy tedious** — 10 fields = 10 lines; miss one → data loss
2. **BaseEntity fields lost** — `id`, `createdAt`, `updatedAt` not in builder (inherited) → new entity has `id=null`
3. **Hibernate confusion** — `updated` is NEW instance, not managed; `save()` → INSERT (duplicate user) OR merge semantics (extra SELECT + full-column UPDATE)
4. **Dirty tracking bypass** — merge updates ALL columns even unchanged ones; dirty tracking would send only changed column

### JPA managed entity lifecycle

```
NEW/TRANSIENT (just-built, no id) → save() → MANAGED (tracked, setter mutations → auto UPDATE)
                                              ↓
                                      transaction ends → DETACHED (has id, not tracked)
                                                        → save() = merge (SELECT + UPDATE all columns)
```

**Sweet spot:** operate on MANAGED entities inside `@Transactional` → dirty tracking optimal UPDATEs.

### Why only `@Setter` on `enabled` (not whole class)

- `email`, `passwordHash`, `firstName`, `lastName`, `role` — once-set semantics; no runtime mutation needed
- `enabled` — admin-approval needs toggle
- Class-level `@Setter` would expose mutators for ALL fields → breaks invariants (e.g., `user.setPasswordHash("plaintext")` catastrophe)
- Field-level `@Setter` = **selective mutability** — surface-area control

### Better pattern (SDE2 bonus — DDD rich domain)

Future refactor replaces `@Setter` with business methods:

```java
public void enable() {
    if (this.enabled) throw new IllegalStateException("User already enabled");
    this.enabled = true;
}

public void disable() {
    if (!this.enabled) throw new IllegalStateException("User already disabled");
    this.enabled = false;
}
```

**Advantages:**
- Intent clear: `user.enable()` > `user.setEnabled(true)` reads like business language
- Invariants enforced in code (can't double-enable)
- Metrics/logging hooks: `enable()` can log "user X enabled by admin Y"
- Rich domain model (vs anemic entities with all setters)

**MT6 follows original identity pattern (setter);** business-method refactor = future enhancement.

### Interview framing

> *"Entity mutability discipline: `@Getter` all fields, NO `@Setter` at class-level, selective field-level setters only for fields with trivial mutation semantics (simple boolean toggles like `enabled`). Rich domain model takes next step: business methods (`user.enable()`, `user.changeEmail(newEmail)`) encapsulating invariants + emitting domain events. Anemic entities (all-setters everywhere) spread business logic to service layer. SDE2+ systems favor rich entities. Builder for construction, mutation via managed-entity dirty tracking — never builder-based 'update' (creates new instance, bypasses dirty tracking, causes INSERT or full-column merge)."*

---

## Why NOT included (deliberate)

- **No validation annotations** (`@NotBlank`, `@Email`, `@Size`) — those belong on DTOs (MT8), not entities. Entity = persistence focus; DTO = input validation.
- **No `equals`/`hashCode`** — JPA entity equality tricky (id-based pre/post persistence). Lombok `@EqualsAndHashCode` on entities common anti-pattern (can trigger lazy loads).
- **No `@OneToMany refreshTokens`** — relationships come when RefreshToken entity added (MT28).
- **Field-level setters for other fields** — once-set semantics. Future business methods will handle updates.

---

## Done criteria (met)

- [x] `Role.java` enum with USER + ADMIN
- [x] `UserEntity.java` extends BaseEntity
- [x] `@Entity` + `@Table(name = "users")`
- [x] 6 `@Column` annotations matching Flyway V1 exactly (length, nullable)
- [x] `@Enumerated(EnumType.STRING)` on role
- [x] `@Setter` on `enabled` only (not class-level)
- [x] Constructor pattern (`PROTECTED` NoArgs + `PRIVATE` AllArgs + `@Builder`)
- [x] `passwordHash` field name (not `password`)
- [x] primitive `boolean` for `enabled`
- [x] `jakarta.*` imports
- [x] `./mvnw test` — Hibernate schema validation passes

---

## Common pitfalls (interview + personal)

### Pitfall 1: Missing `@Enumerated(EnumType.STRING)`
Default ORDINAL → stored as INT → enum reorder silently corrupts data. **Always explicit STRING.**

### Pitfall 2: `@Setter` class-level
Breaks selective mutability — `user.setPasswordHash("plaintext")` becomes possible → security catastrophe. Field-level only.

### Pitfall 3: Field name `password` (not `passwordHash`)
Misleading — suggests raw password stored. Field name self-documents data shape.

### Pitfall 4: `Boolean` wrapper for `enabled`
Allows null → inconsistent semantic ("is user enabled or unknown?"). primitive `boolean` always definitive.

### Pitfall 5: Trying to "update" via builder
Creates NEW instance → Hibernate sees as transient → INSERT duplicate OR merge (full-column update + extra SELECT). Correct pattern: load managed entity + setter mutation.

### Pitfall 6: `length` mismatch with Flyway
Entity `length=50` vs DB VARCHAR(100) → `ddl-auto=validate` fails at boot. Lengths must match exactly.

### Pitfall 7: Missing `@Entity` annotation
Hibernate ignores class → `UserRepository` (MT7) fails: "entity not managed."

### Pitfall 8: Missing `extends BaseEntity`
Lose id + timestamps + auditing. Every entity should extend.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT6 (UserEntity + Role)
- Files built: `src/main/java/com/commerce/identity/user/{Role, UserEntity}.java`
- Related MASTER_PLAN entry: Phase 2, MT6 ✅
- Reference: original identity `user/UserEntity.java` + `user/Role.java`
