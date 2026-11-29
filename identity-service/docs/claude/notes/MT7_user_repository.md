# MT7 — `UserRepository`

## One-line summary
Spring Data JPA repository interface. Two derived-query methods: `findByEmail(String)` → `Optional<UserEntity>`, `existsByEmail(String)` → `boolean`. No implementation written — Spring generates it at startup.

---

## The hierarchy

```
Repository<T, ID>                            marker interface
    └── CrudRepository<T, ID>                basic CRUD
        └── PagingAndSortingRepository<T, ID>  + Pageable + Sort
            └── JpaRepository<T, ID>         + JPA extras (flush, saveAll, getReferenceById)
```

**Default: `JpaRepository<T, ID>`.** Includes everything from ancestors + JPA helpers.

---

## Code shape

```java
public interface UserRepository extends JpaRepository<UserEntity, Long> {
    Optional<UserEntity> findByEmail(String email);
    boolean existsByEmail(String email);
}
```

**No implementation, no annotations.** Spring Data auto-detects + registers. **No `@Repository`** needed either — the annotation was pre-SB-4 convention; Spring Data handles exception translation + registration automatically.

---

## Derived query naming

Pattern: `findBy<Property><Comparator>...And<Property>...`

Spring parses the method name at startup → generates SQL.

Examples:
```java
Optional<UserEntity> findByEmail(String email);
List<UserEntity> findByRoleAndEnabled(Role role, boolean enabled);
List<UserEntity> findByFirstNameStartingWith(String prefix);
boolean existsByEmail(String email);
long countByEnabled(boolean enabled);
```

---

## Three return verbs

- `findBy...` → `Optional<T>` (single) or `List<T>` (multiple).
- `existsBy...` → `boolean`. **Faster than `findBy + isPresent()`.** Spring generates `SELECT 1 FROM users WHERE email = ? LIMIT 1`.
- `countBy...` → `long`.

---

## `Optional<T>` returns — not raw null

```java
Optional<UserEntity> findByEmail(String email);
```

Spring Data returns `Optional.empty()` when no match. Call site:
```java
UserEntity user = userRepo.findByEmail(email)
    .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
```

**Rule:** single-result finds use `Optional<T>`. Raw nullable `UserEntity` is a pre-Java-8 habit.

---

## `existsByEmail` vs `findByEmail().isPresent()`

Both work. **Prefer `existsBy` when you only need the boolean.**

- `existsBy` → `SELECT 1 FROM users WHERE email = ? LIMIT 1`. One int.
- `findBy...isPresent()` → `SELECT * FROM users WHERE email = ?`. Full row + object materialization.

5-10× more data for the second form. Negligible per call, measurable at scale.

---

## Derived query lifecycle

Typo trap: `findByEmial` instead of `findByEmail`?

Spring Data parses method names **at bean-registration time (boot)**. Property mismatch → boot fails with:
```
PropertyReferenceException: No property 'emial' found for type 'UserEntity'; Did you mean 'email'?
```

**Caught in CI / local before deploy.** Compare to raw `@Query("SELECT u FROM UserEntity u WHERE u.emial = ?1")` — fails at query time, not boot time.

**Derived queries are safer.** Use them when you can.

---

## When derived queries break down

- 5+ `WHERE` conditions → method name gets ugly (`findByFirstNameAndLastNameAndEnabledAndRoleAndCreatedAtAfter(...)`).
- `JOIN` across entities → awkward.
- Dynamic filters (some fields optional) → impossible.

**Escape hatches:**
- `@Query("...")` — JPQL by hand.
- `@Query(value = "...", nativeQuery = true)` — raw SQL.
- `JpaSpecificationExecutor<T>` — composable, dynamic predicates (Week 4 Catalog).

---

## Interview Q&A

**Q: Why no `@Repository` annotation on the interface?**
**A:** Unnecessary. Spring Data JPA auto-discovers interfaces extending `Repository` or its subinterfaces and registers them as beans. Exception translation to `DataAccessException` happens automatically. The annotation was a pre-SB-4 convention and now adds noise.

**Q: What if someone typos a derived-query method name?**
**A:** Spring parses method names at bean-registration time (startup). A typo like `findByEmial` fails boot with `PropertyReferenceException` naming the property and suggesting the correct one. CI catches it before deploy.

**Q: `existsByEmail` vs `findByEmail().isPresent()` — which do you prefer?**
**A:** `existsByEmail` — it generates `SELECT 1 ... LIMIT 1` instead of pulling an entire row. Trivial at single calls, measurable at scale, and expresses intent more clearly.

---

## Gotchas
- `Boolean existsByEmail(...)` (boxed) → Spring handles it but `boolean` (primitive) matches the actual contract (never null).
- Changing the return type to raw `UserEntity` loses null safety — avoid.
- Derived queries are case-sensitive on the entity property name — `findByEMAIL` fails (`UserEntity.EMAIL` doesn't exist).
