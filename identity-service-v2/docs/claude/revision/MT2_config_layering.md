# Identity-v2 MT2 — Config Layering

> **Covers:** identity-v2 MT2 (base + dev + prod properties files; port 8081; `spring.jpa.open-in-view=false`; `spring.profiles.active=dev` default).
> **Rebuild-specific:** replay of catalog MT2 with port 8081 + identity-service naming. Full concept depth in catalog MT2 note.
> **Catalog reference:** [product-service MT2 note](../../../../identity-service/docs_product/claude/revision/MT2_config_layering.md) for profile precedence, 12-Factor principle, relaxed binding.
> **Follow-up:** MT3 (BaseEntity + JPA auditing + DataSource config).

---

## Why we did this MT (purpose)

Hardcoded config (DB URLs, log levels, secrets) in base file = anti-pattern. Different environments (dev laptop, prod cluster, test container) need different values for the **same code artifact**. Solution: **profile-based layering** — base shared defaults, per-profile overrides. Matches 12-Factor App principle #3 "store config in the environment."

**Key takeaway:** same JAR deployed to dev/prod, env vars override at deploy time. No per-env builds.

---

## Coordinates (vs catalog)

| | Catalog | Identity-v2 |
|---|---|---|
| App name | `catalog-service` | `identity-service` |
| Port | 8082 | **8081** |
| Default profile | `dev` | `dev` |
| `spring.jpa.open-in-view` | `false` | `false` |

Rest of concepts identical.

---

## Concept recap (full depth: catalog MT2)

### 1. 3-file layering

```
src/main/resources/
├── application.properties             ← base (always loaded)
├── application-dev.properties         ← when profile = "dev"
└── application-prod.properties        ← when profile = "prod"
```

Base loaded first → profile file overrides on top (same key → profile wins).

### 2. Property source precedence (highest first)

1. CLI args (`--server.port=9090`)
2. OS env vars (`SERVER_PORT=9090`)
3. Java system properties (`-Dserver.port=9090`)
4. `application-{profile}.properties`
5. `application.properties`
6. `@PropertySource`
7. Defaults

### 3. 3 profile activation mechanisms

- Properties file: `spring.profiles.active=dev` (dev default)
- CLI: `./mvnw spring-boot:run -Dspring-boot.run.profiles=prod`
- Env var: `SPRING_PROFILES_ACTIVE=prod java -jar app.jar` ← **production pattern**

### 4. Spring silent on unknown keys

Typos (`spring.profile.active`, `spring.profiles.activate`) silently ignored — Spring doesn't know all possible third-party keys, so `WARN on unknown` would break everything. Verify via boot logs:
- ✅ `The following 1 profile is active: "dev"` — correct
- ❌ `No active profile set, falling back to default` — typo

---

## Property-by-property (why each exists)

### `spring.application.name=identity-service` (base)
**Purpose:** gives log prefix (`[identity-service]`) + distributed tracing identifier + Eureka registration name (future). Critical for multi-service observability.

**Why in base:** environment-independent. Prod/dev same service name.

### `server.port=8081` (base)
**Purpose:** HTTP listen port. Identity on 8081, catalog on 8082 (future: inventory 8083, cart 8084, etc.).

**Why in base:** architectural decision, env-independent. Prod K8s might override via env var but default stays.

### `spring.profiles.active=dev` (base)
**Purpose:** default profile when none specified. Dev-friendly — forget to set env var → safely runs dev (verbose logs, local DB).

**Why in base (NOT dev file):** chicken-and-egg — profile activates only if loaded, and this property loads the profile. Base file guaranteed loaded.

**Production override:** env var `SPRING_PROFILES_ACTIVE=prod` wins over properties file (precedence).

### `spring.jpa.open-in-view=false` (base)
**Purpose:** disable OSIV anti-pattern. Hibernate session should NOT extend to view rendering phase. Prevents lazy-loading N+1 bugs.

**Why in base:** architectural decision, env-independent. Even if JPA not loaded yet (MT3), Boot silently ignores — pre-setting for future-proof.

**Interview framing:** *"OSIV default `true` is Spring Boot legacy. Industry consensus 2018+: always disable. Yeh architectural decision hai, not environment-specific — hence base file, not dev-only."*

### `logging.level.com.commerce.identity=DEBUG` (dev)
**Purpose:** your own package code's `log.debug(...)` statements visible during development.

**Why package-scoped (not root):** root DEBUG would flood logs with Hibernate SQL + Spring internals + Tomcat noise. Signal/noise ratio destroyed. Package-scoped = sirf your code verbose.

**Why dev-only:** prod log volume cost + noise. Prod explicitly overrides to INFO.

### `logging.level.org.springframework.web=DEBUG` (dev)
**Purpose:** Spring MVC request processing visibility — which controller matched, which handler fired, validation details, exception resolution.

**Why dev-only:** 1000 req/sec × 5 DEBUG lines = log explosion in prod. Dev debugging essential; prod silence.

**Interview framing:** *"Framework DEBUG logging essential for debugging 404s/400s/misconfigured routes — Spring MVC internal flow black-box at INFO. Prod toggle to INFO (volume + cost). Profile files perfect for this split."*

### `logging.level.*=INFO` (prod)
**Purpose:** explicit override of dev DEBUG. Belt-and-suspenders approach — even if someone changes base defaults, prod INFO enforced.

**Why both package AND framework overrides:** defensive. Each DEBUG line carries cost at scale; explicit INFO caps prod verbosity.

---

## Common pitfalls (interview + personal)

### Pitfall 1: Property key typos (silent failure)
```properties
spring.profile.active=dev        ← ❌ singular (missing 's')
spring.profiles.activate=dev     ← ❌ verb instead of adjective
spring.active.profiles=dev       ← ❌ word order wrong
spring.profiles.active=dev       ← ✅ correct
```
**Spring silently ignores all unknown keys.** Verify via boot logs.

### Pitfall 2: Everything in base file
Dev-specific `logging.level.com.commerce=DEBUG` in base → leaks to prod. Then prod file needs explicit INFO override for each (whack-a-mole).

**Rule:** base = env-independent; profile files = env-specific overrides.

### Pitfall 3: `spring.profiles.active` in profile file
Chicken-and-egg — profile tabhi activate hoga jab property load ho, property tabhi load hogi jab profile active ho. Always in base.

### Pitfall 4: Secrets in properties files
Prod file mein `spring.datasource.password=realPassword123` → git mein commit = leak forever. Use `${DB_PASSWORD}` env var placeholders.

### Pitfall 5: Missing trailing newline
Unix convention violates; git diffs messy. Minor but fix.

### Pitfall 6: `javax.*` vs `jakarta.*` namespace (Spring Boot 3)
Spring Boot 3 uses `jakarta.*` namespace. If you accidentally use `javax.persistence.*` imports (from older examples), compile fails at build-time.

---

## Final file contents

### `src/main/resources/application.properties`
```properties
spring.application.name=identity-service
server.port=8081
spring.profiles.active=dev
spring.jpa.open-in-view=false
```

### `src/main/resources/application-dev.properties`
```properties
logging.level.com.commerce.identity=DEBUG
logging.level.org.springframework.web=DEBUG
# spring.jpa.show-sql=true     # MT4 mein uncomment jab JPA add hoga
```

### `src/main/resources/application-prod.properties`
```properties
logging.level.com.commerce.identity=INFO
logging.level.org.springframework.web=INFO

# DB URL + secrets env vars se inject honge (MT3 mein add karenge):
# spring.datasource.url=${DB_URL}
# spring.datasource.username=${DB_USERNAME}
# spring.datasource.password=${DB_PASSWORD}
```

---

## Done criteria (met)

- [x] 3 properties files at correct paths
- [x] Base: app name + port 8081 + `spring.profiles.active=dev` + `open-in-view=false`
- [x] Dev: DEBUG log levels for own package + Spring web
- [x] Prod: INFO overrides for both
- [x] `./mvnw test` → log shows `profile active: "dev"` + `[identity-service]` prefix
- [x] Typo `spring.profiles.activate` caught + fixed to `active`

---

## Lessons learned (process)

### Repeat category of error from catalog
Both catalog MT2 + identity-v2 MT2 had `spring.profiles.active` typos (different specific errors). Pattern: property key semantics subtle — "active" (adjective = state) vs "activate" (verb = action). **Mental model fix:** property describes a state ("which are active"), not an action.

### Always verify via boot logs
Don't trust "file saved = works." Property-based config fails silently on typos. Boot logs are the source of truth:
- ✅ `profile active: "dev"` — profile loaded
- ❌ `No active profile set` — key wrong
- ✅ `[identity-service]` prefix — `spring.application.name` loaded
- ❌ `[application]` prefix — name key wrong

---

## Source session

- Session date: 2026-11-28
- MT: identity-service-v2 MT2 (config layering)
- Files built: 3 properties files under `src/main/resources/`
- Related MASTER_PLAN entry: Phase 1, MT2 ✅
- Reference: catalog MT2 revision note (full concept depth)
