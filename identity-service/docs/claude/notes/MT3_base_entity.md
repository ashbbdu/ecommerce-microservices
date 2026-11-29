# MT3 — `BaseEntity` via `@MappedSuperclass` + JPA auditing

## One-line summary
Abstract `@MappedSuperclass` carrying `id`, `createdAt`, `updatedAt` for every entity. Auto-populated via Spring Data JPA auditing. Null-safe equals + stable hashCode.

---

## `@MappedSuperclass` vs `@Entity + @Inheritance`

| | `@MappedSuperclass` | `@Entity + @Inheritance(SINGLE_TABLE)` |
|---|---|---|
| Creates DB table for parent? | ❌ No | ✅ Yes (shared with children, discriminator column) |
| Queryable? | ❌ `em.find(BaseEntity.class, ...)` fails | ✅ Yes |
| Use case | Share FIELDS across entities (DRY) | True IS-A hierarchy |

**For sharing fields → `@MappedSuperclass`. For true inheritance → `@Inheritance`.**

---

## JPA auditing — four pieces, all required

1. `@EntityListeners(AuditingEntityListener.class)` on `BaseEntity`.
2. `@CreatedDate` on `createdAt`.
3. `@LastModifiedDate` on `updatedAt`.
4. `@EnableJpaAuditing` on main class or `@Configuration`.

Miss any → auditing silently inert. No error.

---

## `Instant` vs `LocalDateTime` vs `OffsetDateTime`

| Type | Timezone? | Use for |
|---|---|---|
| `LocalDateTime` | None (ambiguous) | **Never for timestamps** |
| `OffsetDateTime` | Offset | API responses to clients who care about timezone |
| **`Instant`** | **Always UTC** | **DB timestamps.** Default choice. |

MySQL stores `Instant` as `DATETIME(6)` (microsecond precision). Hibernate handles conversion.

---

## The equals/hashCode trap (iron-rule interview question)

### Why we override

Two `userRepo.findById(42L).get()` calls return different Java objects. Default `Object.equals` says they're not equal. Collections (`HashSet.contains`, caches) break.

### Naive fix (BUG)

```java
@Override public int hashCode() { return Objects.hash(id); }
```

**Breaks hash stability.** `id` is `null` until save → hash changes after save → `HashSet` loses the object.

### The correct pattern

```java
@Override
public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof BaseEntity other)) return false;
    return id != null && id.equals(other.id);   // unsaved entities only equal to themselves
}

@Override
public int hashCode() {
    return getClass().hashCode();   // CONSTANT per class — stable throughout entity lifecycle
}
```

**Three invariants to memorize:**
1. **Reference equality isn't enough** — same row from DB = same entity.
2. **Null-safe id equality** — unsaved entities aren't equal to anything but themselves.
3. **Stable hashCode** — never changes during entity lifetime; collections depend on this.

---

## Code shape

```java
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // getters only — no setters (JPA uses reflection)
    // equals + hashCode as shown above
}
```

**`updatable = false` on `createdAt`** = belt-and-suspenders; even if someone calls `setCreatedAt`, Hibernate skips the column in UPDATE statements.

---

## `@GeneratedValue` strategies

| Strategy | Behavior | Use for |
|---|---|---|
| `IDENTITY` | DB auto-increment column | **MySQL (what we use)** |
| `SEQUENCE` | DB sequence | PostgreSQL / Oracle |
| `TABLE` | Hibernate manages via a counter table | Legacy; slow |
| `AUTO` | Hibernate picks | **Avoid — be explicit** |

---

## Interview Q&A

**Q: Why `@MappedSuperclass` and not `@Entity`?**
**A:** `BaseEntity` isn't itself queryable — I don't want `em.find(BaseEntity.class, 42)`. I just want three fields on every entity. `@MappedSuperclass` tells Hibernate "copy these into each child's table" without creating a parent table or inheritance semantics.

**Q: Walk me through your equals/hashCode.**
**A:** Three invariants. Reference equality isn't enough — same DB row = same entity. Null-safe id equality — unsaved entities aren't equal to anything but themselves. Stable hashCode — I return `getClass().hashCode()`, constant per entity class regardless of whether `id` is set, because collections depend on hashCode never changing during the object's lifetime.

**Q: Why `Instant` instead of `LocalDateTime`?**
**A:** `LocalDateTime` has no timezone — ambiguous for a timestamp. `Instant` is UTC by definition, serializes to ISO-8601, and arithmetic is unambiguous. MySQL stores it as `DATETIME(6)` with microsecond precision.

**Q: Why `@Enumerated(STRING)` and not `ORDINAL`?** (preview — comes up with Role in MT6)
**A:** `ORDINAL` stores the enum's position (0, 1, 2). Reorder the enum or insert a value → every existing row is now mislabeled. Silent data corruption. `STRING` stores the name — reorder-safe.

---

## Gotchas
- Forgot `@EnableJpaAuditing` → `createdAt` / `updatedAt` stay null. No error at boot.
- Setters on BaseEntity → nothing — JPA uses reflection. Setters would just expose a footgun (`user.setId(42L)`).
- Making `BaseEntity` non-abstract → `new BaseEntity()` becomes legal. Which is weird. Keep it `abstract`.
