# MT-P1 — Config Binding Learnings (mid-MT notes)

> **Status:** Learning notes from JwksProperties setup session (2026-12-12).
> Will be consolidated into main MT-P1 revision note after MT-P1 completes.
> Reusable across future services (order, notification, chat — all will face similar config questions).

---

## Session context

While setting up `JwksProperties` record with `@Validated` + `@ConfigurationProperties`, we hit confusing validation behavior. Hours of debugging revealed **three Spring Boot behaviors** that look like bugs but are documented features. These are critical SDE2 interview knowledge.

---

## Learning 1 — Spring Boot's Relaxed Environment Binding ⭐

### The feature
Spring Boot **automatically maps environment variables to property names** without any explicit `${}` placeholder in properties file.

### Mapping rule
```
Env var:  UPPERCASE_WITH_UNDERSCORES
Property: lowercase.with.dots.and-dashes
```

### Examples
| Env Var | Auto-maps to Property |
|---|---|
| `IDENTITY_JWKS_URL` | `identity.jwks.url` |
| `IDENTITY_JWKS_CACHE_TTL` | `identity.jwks.cache-ttl` |
| `IDENTITY_JWKS_EXPECTED_ISSUER` | `identity.jwks.expected-issuer` |
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` |

### Why this matters
- **12-Factor App compliance** — config comes from environment, zero file dependency in prod
- **Properties file becomes documentation** — not a hard requirement for binding to work
- **Silent gotcha** — if env var name doesn't match property naming pattern, it won't auto-bind (user named `IDENTITY_JWT_ISSUER` but property was `identity.jwks.expected-issuer` → NO auto-match)

### What broke us
We named env var `IDENTITY_JWT_ISSUER` expecting it to bind to `identity.jwks.expected-issuer`. Relaxed binding couldn't match (different middle parts: `JWT` vs `JWKS_EXPECTED`). We had to either:
1. Rename env var to `IDENTITY_JWKS_EXPECTED_ISSUER` (chose this)
2. OR add explicit property line `identity.jwks.expected-issuer=${IDENTITY_JWT_ISSUER}` as bridge

### Interview talking point
> *"Spring Boot's relaxed environment binding auto-maps uppercase-underscore env vars to lowercase-dot property names. This aligns with 12-factor config principle — properties file documents expected keys with optional dev defaults, env vars remain source of truth in production. The gotcha: naming misalignment silently fails to bind, so validation annotations like `@NotBlank` are essential for catching misnamed env vars at startup."*

---

## Learning 2 — Property placeholder resolution with/without defaults

### Two patterns

**Pattern A — No default (fail-fast):**
```properties
identity.jwks.url=${IDENTITY_JWKS_URL}
```
- Env var set → value used
- Env var missing → **placeholder stays as literal string** `"${IDENTITY_JWKS_URL}"` OR Spring throws `IllegalArgumentException` (depends on context)
- Combined with `@NotBlank` + `@URL` → validation catches it

**Pattern B — With default (dev convenience):**
```properties
identity.jwks.cache-ttl=${IDENTITY_JWKS_CACHE_TTL:PT30M}
```
- Env var set → env value used
- Env var missing → **default `PT30M` kicks in**
- Validation passes on default value

### When to use which

| Property type | Recommended pattern | Example |
|---|---|---|
| URLs to external services | A (fail-fast) | `identity.jwks.url` |
| Secrets (DB password, JWT keys) | A (fail-fast) | `spring.datasource.password` |
| Issuer IDs, service names | A (fail-fast) | `identity.jwks.expected-issuer` |
| Timeouts | B (sensible default) | `connect-timeout=${...:PT5S}` |
| Cache sizes | B | `max-cache-size=${...:10}` |
| TTLs | B | `cache-ttl=${...:PT30M}` |

### Why the split
- **Critical config missing → wrong behavior** → better crash than run wrong
- **Non-critical missing → slow/suboptimal behavior** → okay to run with safe default

---

## Learning 3 — Validation only fires on BOUND null, not MISSING properties

### The behavior

| Scenario | Record field value | `@NotBlank` behavior |
|---|---|---|
| Property present with valid value | "actual-value" | ✅ pass |
| Property present with empty value | `""` | ❌ fail cleanly |
| Property line commented out + no matching env var | `null` | ❌ fail cleanly |
| Property line commented out + matching env var via relaxed binding | "actual-value" | ✅ pass (relaxed binding wins) |
| Placeholder `${X}` with X missing + no default | `null` OR `"${X}"` literal | Depends on Spring Boot version |

### Our Learning 1 + 2 + 3 combined explains why some commented properties "didn't break the app"

If env var `IDENTITY_JWKS_URL` is in `.env` AND dev.properties line `identity.jwks.url=${IDENTITY_JWKS_URL}` is commented out:
1. Property file has no value
2. Relaxed binding kicks in: `IDENTITY_JWKS_URL` → `identity.jwks.url` → direct map
3. Record field bound with env value
4. **App runs fine** (which initially looked like validation not working)

---

## Learning 4 — `.env` file syntax — bash rules apply

### Comment prefix
```bash
# This is a comment (CORRECT)
; This is NOT a comment (WRONG — ; is command separator in bash)
```

### Export syntax
```bash
export VAR=value          # OK
export VAR="value"        # OK for strings with spaces/special chars
VAR=value                 # DOES NOT export (just a local shell var)
```

### Critical for sourcing
```bash
source .env     # Loads vars into current shell
./mvnw ...      # Inherits those vars via process env
```

If `.env` has syntax error (like `;` prefix), sourcing may:
- Silently skip bad lines → app runs with partial env → confusing debug
- OR error loudly → good

Always verify after sourcing:
```bash
source .env && echo "OK: $?"
env | grep IDENTITY   # confirm expected vars present
```

---

## Learning 4.5 — Stale shell env vars leak into child processes (DEBUG GOTCHA) 🧨

**Hit again in order-service MT-O2 Step 3 (2026-12-18).** Critical to remember.

### The symptom

You want to **test** that `@NotBlank` validation fires when a property is missing. You:
1. Delete `export IDENTITY_JWKS_EXPECTED_ISSUER=...` from `.env`
2. Comment the matching line in `application-dev.properties`
3. Run `source .env && ./mvnw spring-boot:run`
4. **App starts successfully — validation DIDN'T fire** 🤔

### Why — `source` adds, never removes

```bash
# First run (earlier in session):
source .env
# → Shell gets: IDENTITY_JWKS_EXPECTED_ISSUER=identity-service-v2

# Later: delete the export line from .env

# Run again:
source .env
# → Shell EXECUTES remaining lines
# → Does NOT un-export previously-set variables
# → IDENTITY_JWKS_EXPECTED_ISSUER STILL SET in shell from earlier source

./mvnw spring-boot:run
# → Maven inherits parent shell's env
# → Spring Boot sees IDENTITY_JWKS_EXPECTED_ISSUER via relaxed binding
# → Validation passes
```

**`source` is additive. It does NOT reset to the file's current state.**

### Fix — 3 approaches

#### Option A — `unset` the specific variable
```bash
unset IDENTITY_JWKS_EXPECTED_ISSUER
echo "VAR=[$IDENTITY_JWKS_EXPECTED_ISSUER]"   # should print: VAR=[]
./mvnw spring-boot:run
```

#### Option B — Fresh terminal
Close current terminal → open new one → `cd` to project → `source .env` → run.
New shell starts with clean env.

#### Option C — Empty value (easiest for test)
In `.env`:
```bash
export IDENTITY_JWKS_EXPECTED_ISSUER=""
```
Env var IS set but value is empty string. `@NotBlank` catches empty → fires.

### Verify stale var exists (debugging command)

If validation isn't firing when you expect it to, first check:
```bash
echo "VAR=[$IDENTITY_JWKS_EXPECTED_ISSUER]"
```

- `VAR=[]` → truly unset, something else is wrong
- `VAR=[identity-service-v2]` → stale shell var, use Option A/B

### Interview angle — hermetic environments

> *"Shell-based env vars leak across sessions. `source` adds to env but never removes. For reliable testing, use fresh terminals or container-isolated environments (Docker, Testcontainers, CI/CD builds). Dev machines with long-lived shells often pass tests that fail in CI because CI starts from pristine env."*

**This is why 12-factor apps favor env vars IN containers, not shell-sourced locally.**

### Prevention habits

- When testing config validation: `unset` the specific var explicitly
- When "it works on my machine but not in CI": first thing to check — stray env vars in your shell
- `env | grep PATTERN` to inspect current shell env
- Treat `.env` as a WRITE operation, not state sync — editing the file doesn't retroactively fix shell state

---

## Learning 5 — Record `@Validated` IS working

Initial suspicion was that `@Validated` on records in Spring Boot 3.3.5 might be broken. **It's not.** Our `JwksProperties` record correctly enforces:
- `@NotBlank` on strings
- `@NotNull` on Duration, Integer
- `@URL` on url string
- `@Min(1)` on Integer size

Validation fires at startup via `ValidationBindHandler` → BindException → `APPLICATION FAILED TO START` message.

The tests that "didn't fail" were all due to Learning 1 (relaxed binding filled in the gap) or Learning 2 (default kicked in), not validator malfunction.

---

## Checklist for future services (order, notification, chat)

When adding `@ConfigurationProperties` records in new services:

- [ ] Name env vars to MATCH property names via relaxed binding rule (saves placeholder lines)
- [ ] Add `@Validated` class-level annotation (missed = silent ignore)
- [ ] Use wrapper types (Integer, Boolean) not primitives (fail-fast on missing)
- [ ] Use `@NotBlank` on String, `@NotNull` on everything else
- [ ] Decide per-field: fail-fast (no default) vs sensible-default
- [ ] Prod file: strict fail-fast, no defaults
- [ ] Dev file: hybrid with defaults for non-critical
- [ ] `.env` uses `#` for comments, `export VAR=value` syntax
- [ ] `.env.example` committed (without real values)
- [ ] Test with one property missing at a time — confirm validation fires

---

## References

- Spring Boot docs: [Externalized Configuration](https://docs.spring.io/spring-boot/docs/3.3.5/reference/html/features.html#features.external-config)
- Spring Boot docs: [Relaxed Binding](https://docs.spring.io/spring-boot/docs/3.3.5/reference/html/features.html#features.external-config.typesafe-configuration-properties.relaxed-binding)
- Identity-v2 MT29 revision note: `../../../identity-service-v2/docs/claude/revision/MT29_rate_limiting.md` — similar `@Validated` record pattern
