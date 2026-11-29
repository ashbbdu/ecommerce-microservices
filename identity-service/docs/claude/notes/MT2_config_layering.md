# MT2 — Config layering + `JwtProperties`

## One-line summary
Split `application.properties` into base + `application-dev.properties`; introduce `JwtProperties` as a validated `record`-based `@ConfigurationProperties` bean; externalize secrets via env-var placeholders.

---

## Core concepts

**Profile layering** = base config + overlay. Base holds things true in every environment; profile overlay (`-dev`, `-prod`) overrides.
- `spring.profiles.active=dev` in base → activates dev overlay by default.
- Dev file wins on conflict.

**Env-var placeholder pattern** = `${ENV_VAR:default-value}`
- Env var set → use it (prod).
- Not set → use default (safe dev value).

**`@ConfigurationProperties(prefix = "jwt")`** = Spring binds all `jwt.*` properties into a typed bean.

**`@Validated`** on that bean = Jakarta annotations (`@NotBlank`, `@Size`) fire at boot → bad values fail-fast.

---

## `@ConfigurationProperties` vs `@Value`

| | `@Value("${jwt.secret}")` | `@ConfigurationProperties(prefix="jwt")` |
|---|---|---|
| Grouping | One field at a time | All `jwt.*` → one typed bean |
| Type safety | String at usage site | Native types (`Duration`, `Integer`, nested) |
| Validation | None | Jakarta annotations fire at boot |
| IDE autocomplete | None | With `spring-boot-configuration-processor` → yes |
| **Rule** | **One-off values only** | **≥2 related properties** |

---

## Code shape

```java
@ConfigurationProperties(prefix = "jwt")
@Validated
public record JwtProperties(
    @NotBlank @Size(min = 32) String secret,
    @NotNull Duration expiration,
    @NotBlank String issuer
) {}
```

Register: `@EnableConfigurationProperties(JwtProperties.class)` on main class OR a `@Configuration`.

**Duration parsing** — Spring Boot auto-converts strings:
- `jwt.expiration=1h` ✓
- `jwt.expiration=PT1H` ✓ (ISO-8601)
- `jwt.expiration=12000` ✗ (ambiguous — no unit)

---

## Property source resolution order (first match wins)

1. Command-line args
2. OS env variables
3. Java system properties (`-D...`)
4. `application-{profile}.properties`
5. `application.properties` (base)
6. `@PropertySource` on config classes
7. `@Value` defaults

---

## Interview Q&A

**Q: Why `@ConfigurationProperties` instead of `@Value`?**
**A:** Three reasons. Type safety — `Duration` not `String`, no "is this ms or seconds" bugs. Fail-fast — bad values crash boot with file/line/property/constraint named. Testability — mock one typed bean instead of a dozen `@Value` fields.

**Q: How do you keep secrets out of git?**
**A:** Env-var placeholder: `${JWT_SECRET:dev-safe-default}`. Dev default is OK to commit (it's dev-only). Prod sets `JWT_SECRET` as an env variable — it overrides the file.

**Q: What's `spring.jpa.open-in-view=false` for?**
**A:** Explicitly disables Spring's default of keeping Hibernate session open for the entire HTTP request. Default `true` hides lazy-loading bugs; `false` forces explicit transaction boundaries. SDE2 bar: always `false`.

---

## Gotchas
- `@ConfigurationProperties` bean needs **either** `@EnableConfigurationProperties(X.class)` **or** `@ConfigurationPropertiesScan` to be picked up — otherwise it's inert.
- Spring auto-redacts property names containing "secret" / "password" in error messages — but still never log the full bean.
- IntelliJ run button may use stale `target/classes/*.properties` if "Build project automatically" isn't on. `mvn spring-boot:run` always refreshes.

---

## The boot failure demo (worth burning in)

Set `jwt.secret=short` → boot fails with:
```
Binding to target JwtProperties failed:
    Property: jwt.secret
    Value: "..."                          ← auto-redacted
    Origin: application-dev.properties - 9:12
    Reason: size must be between 32 and 2147483647
```

**This is the whole payoff.** Config error = fail at boot with precise location, not NPE at runtime.
