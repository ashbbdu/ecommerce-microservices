# MT6 — `UserEntity` extending `BaseEntity`

## One-line summary
JPA entity for `users` table. Six fields of its own, three inherited (id/createdAt/updatedAt). `Role` as a Java enum via `@Enumerated(STRING)`. Primitive `boolean enabled`. Lombok for getters + controlled constructors only.

---

## The class shape

```java
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class UserEntity extends BaseEntity {

    @Column(name = "email", nullable = false, length = 100, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;
}
```

---

## Why `@Enumerated(STRING)` and not `ORDINAL` (interview trap)

`@Enumerated(ORDINAL)` stores the enum's position: 0, 1, 2. **Catastrophic in prod.** Reorder the enum or insert a value in the middle → every existing row now points to the wrong value. Silent data corruption.

`@Enumerated(STRING)` stores the name: `"USER"`, `"ADMIN"`. Reorder-safe. Rename is dangerous (but `ddl-auto=validate` catches it on next boot).

**Always STRING.**

---

## Why primitive `boolean enabled` (not `Boolean`)

The DB column is `NOT NULL DEFAULT FALSE` → always has a value. Primitive expresses that invariant. `Boolean` would allow `null` which doesn't match the DB.

**Rule:** use primitives for always-present fields; wrapper only when "could be absent" is meaningful.

---

## Why `passwordHash`, not `password`

Field never holds plaintext. Only the bcrypt-hashed value. Name tells future-you + any reviewer: "this is already hashed; don't compare directly."

Prevents the bug class where someone writes `if (user.password.equals(inputPassword))` because the name misled them.

---

## Why `@Column(name = "...")` on every field

- **Readability** — reader doesn't need to know the naming strategy.
- **Rename safety** — rename `firstName` → `givenName` in Java and `@Column(name = "first_name")` keeps the SQL stable.
- **Interview defense** — "I pin column names explicitly" > "I rely on implicit strategy."

---

## Lombok on entities — the three traps

**NEVER use `@Data` on entities:**
1. Generates `equals/hashCode` over all fields → shadows BaseEntity's correct id-based ones.
2. Generates `toString` with every field → includes `passwordHash` → leaks into logs.
3. Generates public setters → `user.setId(42L)` becomes legal → footgun.

**Safe set:**
- `@Getter` — fine
- `@NoArgsConstructor(access = PROTECTED)` — JPA needs it, external can't call it
- `@AllArgsConstructor(access = PRIVATE)` — only builder uses it
- `@Builder` — fluent construction
- **No `@Setter`.** Add setters by hand only for fields that genuinely need mutation (e.g., `setEnabled` for admin approval).
- **No `@ToString` auto** (or if you must, `@ToString(exclude = "passwordHash")`).

---

## Validation annotations — NOT on entities

Entities are "trust what's in the DB." Validation (`@NotBlank`, `@Email`) belongs on **request DTOs**. Reasons:
- Legacy rows that fail new rules would make reads fail.
- Double validation = double error paths at save-time vs. API-time.

Rule: `@Valid` + Jakarta annotations on **request DTOs only.**

---

## Role enum

```java
public enum Role {
    USER, ADMIN
}
```

Lives in `com.commerce.identity.user` (next to `UserEntity`) — NOT in `dto/` subpackage. `Role` is a persistence concept, not a transport concept.

---

## Interview Q&A

**Q: Why `@Enumerated(STRING)` and not `ORDINAL`?**
**A:** ORDINAL stores enum index. Reorder the enum or insert a value and every existing row points to the wrong value — silent corruption. STRING stores the name — reorder-safe. Rename-dangerous, but `ddl-auto=validate` catches it on next boot.

**Q: Why avoid `@Data` on JPA entities?**
**A:** Three problems. (1) Generates equals/hashCode over all fields, which breaks hash stability on unsaved entities. (2) Generates toString with every field — the `passwordHash` leaks into logs. (3) Generates public setters — removes encapsulation; `user.setId(42L)` becomes legal.

**Q: Why primitive `boolean` instead of `Boolean`?**
**A:** The DB column is `NOT NULL DEFAULT FALSE` — always has a value. Primitive expresses that invariant. `Boolean` allows null which doesn't match the DB.

---

## Gotchas
- Missing `@Enumerated` on an enum field → Hibernate falls back to ORDINAL silently.
- `@AllArgsConstructor` with `private` access → only builder can call it, perfect.
- No getters generated → nothing can read the entity's data; MT9 service breaks when it tries `user.getEmail()`.
- Placing Role under `user.dto.*` → semantic smell; Role is a domain type, not a transport type.
