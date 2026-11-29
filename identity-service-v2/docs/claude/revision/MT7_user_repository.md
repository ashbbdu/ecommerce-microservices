# Identity-v2 MT7 — UserRepository (Spring Data JPA)

> **Covers:** identity-v2 MT7 (`JpaRepository` interface, derived query methods, `existsBy*` optimization).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/user/UserRepository.java` — original pattern.
> **Follow-up:** MT8 (DTOs — `CreateUserRequest` + `UserResponse`).

---

## Why this MT exists

MT6 built `UserEntity` + `Role`. Now **data access layer** needed:
- MT9 UserService needs `findByEmail` (lookup during login — MT13 auth)
- MT9 UserService needs `existsByEmail` (duplicate check during registration)
- MT9 UserService needs `save` (persist new user — inherited for free)

**Layering:** Entity (MT6) → Repository (MT7) → Service (MT9) → Controller (MT10). Clean dependency direction.

---

## Spring Data JPA — interface-only pattern

### Old-school DAO (anti-pattern)
```java
public class UserDao {
    @PersistenceContext EntityManager em;
    public UserEntity findById(Long id) { ... }
    public UserEntity save(UserEntity user) { ... }
    // 30+ lines of boilerplate per entity
}
```

### Spring Data JPA — interface with zero implementation

```java
public interface UserRepository extends JpaRepository<UserEntity, Long> { }
```

Boot time pe Spring Data:
1. Scans classpath for `JpaRepository` sub-interfaces
2. Generates CGLIB/JDK dynamic proxy class runtime
3. Proxy delegates to `SimpleJpaRepository<UserEntity, Long>` backing impl
4. Registers proxy as bean → `@Autowired` works

### Inherited methods (free)

From `CrudRepository`:
- `save(entity)`, `saveAll(entities)`
- `findById(id)`, `findAll()`, `existsById(id)`, `count()`
- `deleteById(id)`, `delete(entity)`, `deleteAll()`

From `PagingAndSortingRepository`:
- `findAll(Sort)`, `findAll(Pageable)` — critical for MT17-style pagination

From `JpaRepository`:
- `flush()`, `saveAndFlush()`, `getReferenceById(id)` — JPA-specific

### Interface hierarchy

```
Repository<T, ID>                     ← marker (empty)
    ↓ extends
CrudRepository<T, ID>                 ← basic CRUD
    ↓ extends
PagingAndSortingRepository<T, ID>     ← pagination + sorting
    ↓ extends
JpaRepository<T, ID>                  ← JPA-specific extras
```

**Our choice: `JpaRepository`** = sweet spot (all above + JPA extras).

### Interview framing

> *"Spring Data JPA interface-only pattern dynamic proxy generation pe depend karta. Boot time pe `@EnableJpaRepositories` ke through classpath scan karta, aur CGLIB/JDK proxy classes generate karta runtime pe jo saari methods `SimpleJpaRepository` backing implementation ko delegate karti. `SimpleJpaRepository` khud JPA's `EntityManager` use karta underlying operations ke liye — `em.find()`, `em.persist()`, `em.merge()`. User sirf declarations likhta, framework code likhta — 'convention over configuration' at its peak."*

---

## Derived query methods — method name → SQL

For queries beyond CRUD, Spring Data generates SQL from method names.

### Pattern
```
<verb>By<Field>[Operator]
```

Verbs: `find`, `exists`, `count`, `delete`

### Our 2 custom methods

```java
Optional<UserEntity> findByEmail(String email);
boolean existsByEmail(String email);
```

Spring Data generates:
- `findByEmail(String)` → `SELECT u FROM UserEntity u WHERE u.email = ?1`
- `existsByEmail(String)` → `SELECT 1 FROM users WHERE email = ? LIMIT 1` (or EXISTS)

### Boot-time validation

Spring Data validates method names at boot:
- Field name must exist on entity
- Typo → boot fail: `Property "emial" not found on type UserEntity`

**Typos caught before serving traffic** — "compile-time-adjacent" validation.

---

## Why `Optional<UserEntity>` for `findByEmail` (not nullable)

```java
Optional<UserEntity> findByEmail(String email);        // ✅ our choice
UserEntity findByEmail(String email);                   // ❌ null-unsafe
```

**Advantages of `Optional`:**
- **Compile-time nullability signal** — IDE highlights "may be empty"
- **Forces explicit handling**:
  ```java
  userRepository.findByEmail(email)
      .orElseThrow(() -> new ResourceNotFoundException("..."))
      .getEnabled();
  ```
- **No NPE risk** — can't accidentally `.getEnabled()` on null
- **Composable** — `.map(...)`, `.ifPresent(...)` chain-friendly

**Industry convention:** lookup-by-key methods return `Optional` since Java 8.

### Interview framing

> *"`Optional` return types nullability ko API contract mein encode karti. Pre-Java 8 nullable returns silent — IDE/compiler can't warn 'you forgot null check.' `Optional` compile-time nullable — caller must consciously handle empty case via `.orElseThrow`/`.map`/`.ifPresent`. Industry rule: repository lookup-by-non-primary-key methods return `Optional` since Java 8."*

---

## Why `existsByEmail` over alternatives (SDE2 interview filter)

Three ways to check "does user with this email exist":

### Option A: `findByEmail(email).isPresent()`
```sql
SELECT * FROM users WHERE email = ?        -- ❌ full row fetch + ORM hydration
```
Fetches entire row, hydrates `UserEntity` object. Wasteful.

### Option B: `countByEmail(email) > 0`
```sql
SELECT COUNT(*) FROM users WHERE email = ?  -- ❌ full scan to count
```
Counts all matches even though we only need "at least one."

### Option C (OUR CHOICE): `existsByEmail(email)`
```sql
SELECT 1 FROM users WHERE email = ? LIMIT 1
-- or (dialect-dependent)
SELECT EXISTS(SELECT 1 FROM users WHERE email = ?)
```
**Short-circuits at first match.** O(1) with indexed column (our `email` has `uk_users_email` UNIQUE → implicit B-tree index).

### Interview framing

> *"`existsBy<Field>` hamesha prefer karo existence checks ke liye — short-circuit SQL generate hoti jo first match pe stop karti. `findBy<Field>.isPresent()` full row fetch + ORM hydration = wasteful. `countBy<Field> > 0` full scan = still wasteful. Our `email` UNIQUE constraint creates implicit index → `existsByEmail` = O(1) lookup. Registration dedup check is hot path — micro-optimization matters at scale."*

---

## Why NO `@Repository` annotation

**Not needed** for JpaRepository sub-interfaces.

- Spring Data **automatically detects** them via `@EnableJpaRepositories` (auto-enabled by Spring Boot)
- Exception translation (JDBC → Spring's `DataAccessException`) also automatic via proxy
- `@Repository` is for traditional `@Component`-style DAO classes — not Spring Data interfaces

Convention: don't add on JpaRepository interfaces. Original identity doesn't. Idiomatic.

---

## Why NO `JpaSpecificationExecutor`

Catalog's `ProductRepository` extended `JpaSpecificationExecutor<ProductEntity>` for dynamic filters (category + price range + name contains). **User identity scope has no such need:**
- Lookups by email (unique key) or id
- No "search users by role + enabled status + name pattern" use case yet

**YAGNI** — add later if admin dashboard needs user search.

---

## `SimpleJpaRepository` — backing impl recap

When you call `userRepository.save(user)`:

```
userRepository.save(user)                         ← your code
    ↓
UserRepository$$EnhancerBySpringCGLIB_xxxx.save(user)   ← dynamic proxy
    ↓
SimpleJpaRepository<UserEntity, Long>.save(user)        ← backing impl
    ↓
if (entityInformation.isNew(user)) {
    entityManager.persist(user);                  ← JPA API — INSERT
} else {
    return entityManager.merge(user);             ← UPDATE semantics
}
    ↓
Hibernate SessionImpl.persist() / merge()
    ↓
JDBC → MySQL
```

`SimpleJpaRepository` has `private final EntityManager entityManager` (constructor-injected).

---

## Final file content

```java
package com.commerce.identity.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByEmail(String email);

    boolean existsByEmail(String email);
}
```

### Line-by-line "why"

- `package com.commerce.identity.user;` — feature-sliced (same as UserEntity)
- `JpaRepository<UserEntity, Long>` — entity type + ID type matching BaseEntity
- `Optional<UserEntity> findByEmail` — email lookup with null-safety
- `boolean existsByEmail` — optimal dedup check (short-circuit SQL)
- No `@Repository` — redundant
- No implementation — Spring Data generates proxy
- `public` keyword on methods implicit (interface default)

---

## What's missing (deliberate)

- **No `JpaSpecificationExecutor`** — no dynamic filtering needed in identity
- **No `@Query` custom JPQL** — basic derived methods sufficient
- **No `findByRole(Role)`** — admin dashboard feature; add when needed
- **No `countByEnabled(boolean)`** — stats feature; future
- **No pagination methods** — `findAll(Pageable)` inherited; no custom pagination query needed

---

## Done criteria (met)

- [x] Interface at `user/UserRepository.java`
- [x] Extends `JpaRepository<UserEntity, Long>`
- [x] `Optional<UserEntity> findByEmail(String)`
- [x] `boolean existsByEmail(String)`
- [x] No `@Repository` annotation
- [x] Boot clean — proxy generated

---

## Common pitfalls

### Pitfall 1: `class` instead of `interface`
Compile error — can't extend `JpaRepository` as class.

### Pitfall 2: Wrong ID type
`JpaRepository<UserEntity, Integer>` when BaseEntity uses `Long` — mismatch.

### Pitfall 3: Returning nullable `UserEntity` instead of `Optional`
Null-unsafe, caller must remember null check, NPE risk.

### Pitfall 4: `findByEmail(String).isPresent()` for existence check
Full row fetch + ORM hydration. Use `existsByEmail` instead.

### Pitfall 5: `countByEmail(email) > 0` for existence check
Full scan to count. Use `existsByEmail` (short-circuit).

### Pitfall 6: Method name typo
`findByMail`, `findByEmial` → boot fail with "Property not found."

### Pitfall 7: Adding `@Repository`
Redundant on JpaRepository interfaces; not harmful but non-idiomatic.

### Pitfall 8: Missing `Optional` import
`Optional<UserEntity>` compile fail without `import java.util.Optional;`.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT7 (UserRepository)
- Files built: `src/main/java/com/commerce/identity/user/UserRepository.java`
- Related MASTER_PLAN entry: Phase 2, MT7 ✅
- Reference: original identity `user/UserRepository.java`
