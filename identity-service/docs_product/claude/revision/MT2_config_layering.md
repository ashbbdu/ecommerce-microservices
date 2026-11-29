# MT2 — Config Layering (profiles + property sources)

> **Covers:** product-service MT2 (base `application.properties` + dev/prod profile files + port 8082 + profile activation).
> **Concepts:** profile-based config layering, property source precedence, 12-Factor App principle #3, common footguns.
> **Prerequisite:** MT1 (project scaffolding) — must be done first.
> **Follow-up:** MT3 (JPA + BaseEntity + auditing).

---

## Part A — Problem: hardcoded config sucks

Suppose tumne sab config ek `application.properties` mein hardcode kar di:
```properties
spring.application.name=catalog-service
server.port=8082
spring.datasource.url=jdbc:mysql://localhost:3306/catalog
spring.datasource.password=root
logging.level.root=DEBUG
```

**Dev mein fine chalega.** Prod deployment pe problem:
- DB URL alag hai (prod cluster, not localhost)
- Password secret hai — repo mein commit nahi hona chahiye
- Log level `DEBUG` prod mein chalaoge → log noise explosion, PII leak risk, performance hit

**Solutions ka galat tareeka** — har env ke liye alag JAR build karna. Build artifact environment-specific ban gaya → reproducibility gone, "it worked in staging" bugs.

**12-Factor App principle #3 (config):**
> *"Store config in the environment. Strict separation of config from code. Same codebase deployed to multiple environments; config injected at deploy time."*

Matlab: **same JAR, environment-specific config injection**.

---

## Part B — Solution: profile-based config layering

Spring Boot ka pattern:

```
src/main/resources/
├── application.properties             ← shared/default (har env mein load hoti hai)
├── application-dev.properties         ← sirf tab load jab profile = "dev"
├── application-prod.properties        ← sirf tab load jab profile = "prod"
└── application-test.properties        ← sirf tab load jab profile = "test" (@SpringBootTest auto)
```

### Rule:
Jab tum active profile set karte ho (e.g., `spring.profiles.active=dev`), Spring load karta hai:
1. `application.properties` (base, always loaded first)
2. `application-{active_profile}.properties` (overrides base — same key = profile wins)

**Base → profile layering.** Base defaults, profile overrides.

### Multi-profile activation (plural `profiles`, not singular!)

```properties
spring.profiles.active=prod,aws-us-east,metrics-enabled
```

Spring saare profiles **comma order mein** load karta hai. Baad wale pehle wale ko override karte hain. Isi wajah se property key **plural** hai — `profiles`, not `profile`.

### Visual

```
Boot sequence:
    ↓
application.properties loaded
    ├── spring.application.name = catalog-service
    ├── server.port             = 8082
    └── logging.level.root      = INFO
    ↓
Active profile = "dev" detected
    ↓
application-dev.properties loaded ON TOP
    ├── logging.level.com.commerce.catalog = DEBUG  (NEW)
    └── logging.level.org.springframework.web = DEBUG (NEW)
    ↓
Final Environment:
    spring.application.name   = catalog-service
    server.port               = 8082
    logging.level.root        = INFO             (from base)
    logging.level.com.commerce.catalog  = DEBUG  (from dev)
    logging.level.org.springframework.web = DEBUG (from dev)
```

---

## Part C — Property source precedence (SDE2 interview filter)

Spring mein properties load hoti hain **ek specific priority order** mein. Highest priority first:

```
1. Command line args           (--server.port=9090)
2. SPRING_APPLICATION_JSON env var
3. OS environment variables    (SERVER_PORT=9090)
4. Java system properties      (-Dserver.port=9090)
5. application-{profile}.properties / .yml   ← profile-specific
6. application.properties / .yml              ← base
7. @PropertySource on @Configuration classes
8. Default properties (set programmatically via SpringApplication.setDefaultProperties)
```

**Matlab:** agar `application.properties` mein `server.port=8082` likha aur command line pe `--server.port=9090` diya, **9090 jeet jayega**. Env vars `application.properties` ko override karti hain.

### Spring Boot Relaxed Binding (bonus)

Ye property keys **sab equivalent** hain — Spring internally normalize kar deta hai:
```
server.port         (kebab-case)
server_port         (underscore)
SERVER_PORT         (env var upper snake)
server.Port         (mixed case)
```

Isi wajah se env var `SERVER_PORT=9090` K8s ConfigMap mein daalo — Spring `server.port` ki tarah use karega automatically. **K8s/Docker friendly.**

### Why env vars > properties files

Prod mein:
- Kubernetes mein secrets `Secret` resources mein hain → pod ke env vars mein mount hote hain
- Docker Compose mein `environment:` section se inject hote hain
- AWS ECS mein task definition se aate hain
- 12-Factor principle: config code se bahar

Code change nahi hota env ke saath — env var change karo, redeploy karo. Clean.

### Interview framing

> *"Spring Boot property source precedence 15+ layers ka hai, but SDE2-relevant order: command line args > env vars > system properties > application-{profile}.properties > application.properties > @PropertySource > defaults. Isi hierarchy ki wajah se same JAR har environment mein deploy ho sakta hai — config environment se inject hoti hai. Yeh 12-Factor App ka principle #3: 'store config in the environment'."*

---

## Part D — Profile activation mechanisms (3 tareeke)

### 1. Properties file se (default)
```properties
# application.properties (base)
spring.profiles.active=dev
```
**Use when:** development default. Dev machine pe no setup required — just run.

**Important:** yeh property **base file mein hi daalo**, kabhi profile-specific file mein nahi:
```properties
# ❌ application-dev.properties mein spring.profiles.active=dev likhna
# chicken-and-egg: profile tabhi activate hoga jab property load ho,
# property tabhi load hogi jab profile activate ho. Loop.
```

### 2. Command line args
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod
# ya
java -jar app.jar --spring.profiles.active=prod
```
**Use when:** manual override, CI/CD scripts.

### 3. Environment variable
```bash
SPRING_PROFILES_ACTIVE=prod java -jar app.jar
```
**Use when:** containers (Docker/K8s). Most common in production.

### Priority order
Priority list upar wali rule follow karta hai: command line > env var > properties file. Matlab even if properties file mein `dev` likha hai, env var mein `prod` diya hai → **prod jeet jayega**.

---

## Part E — Common pitfalls (interview poochh sakte hain)

### Pitfall 1: Typo in `spring.profiles.active` (singular `profile` instead of plural `profiles`)

```properties
# ❌ Spring silently ignores — no error, profile never activates
spring.profile.active=dev

# ✅ Correct
spring.profiles.active=dev
```

**Silent failure** — Spring unknown keys pe error nahi deta. Profile activate nahi hoga, dev file load nahi hogi, aur tumhe pata hi nahi chalega jab tak logs ko dhyaan se nahi dekhoge.

**Debug trick:** boot logs mein ye line dhundo:
- ❌ `No active profile set, falling back to 1 default profile: "default"` → profile key galat
- ✅ `The following 1 profile is active: "dev"` → profile active

**Yaad kaise rakho:** `spring.profiles.active` plural hai kyunki **comma-separated multiple** profiles activate ho sakte hain. Collection = plural.

---

### Pitfall 2: Saari dev-specific config base file mein daal dena

**Wrong:**
```properties
# application.properties
server.port=8082
logging.level.com.commerce.catalog=DEBUG       ← dev-specific!
logging.level.org.springframework.web=DEBUG    ← dev-specific!
spring.jpa.show-sql=true                        ← dev-specific!
```
Dev file empty.

**Problem:**
- Prod mein `logging.level.org.springframework.web=DEBUG` leak hogi → log noise
- `spring.jpa.show-sql=true` leak hogi → every SQL log + perf hit + security risk
- Har property ko prod file mein alag se override karna padega ("whack-a-mole")

**Correct architecture:**
```properties
# application.properties (truly shared)
server.port=8082
spring.application.name=catalog-service
spring.profiles.active=dev

# application-dev.properties (dev-only)
logging.level.com.commerce.catalog=DEBUG
logging.level.org.springframework.web=DEBUG
# spring.jpa.show-sql=true     # MT4 mein uncomment

# application-prod.properties (prod-only)
logging.level.com.commerce.catalog=INFO
# DB URL + secrets env vars se inject honge
```

**Rule of thumb:**

| Base mein likho | Profile file mein likho |
|---|---|
| App name | Log levels |
| Default port | Debug toggles (`show-sql`, verbose Jackson) |
| `spring.profiles.active` (default) | DB URLs (dev=localhost, prod=cluster) |
| Shared feature flags | Secrets placeholders (`${DB_PASSWORD}`) |
| Jackson defaults (date format) | Rate limit tuning |

---

### Pitfall 3: Ineffective property live hona

```properties
spring.jpa.show-sql=true     ← but JPA classpath pe nahi hai yet
```

**Not an error** — Spring Boot ignore kar deta hai agar related auto-config nahi active. But principle galat hai:
- Future-you ko confusion hoga
- Jab JPA add hoga, property suddenly active ho jayegi silently

**Fix:** Comment out with marker — `# TODO MT4: uncomment when JPA added`.

---

### Pitfall 4: Secrets in properties files committed to git

```properties
# ❌ never
spring.datasource.password=prod_password_123
```

**Fix:** env var placeholders:
```properties
spring.datasource.password=${DB_PASSWORD}
```
`DB_PASSWORD` env var se aayega at runtime. Agar missing, Spring startup pe error dega — **fail-fast** behavior.

Advanced: `${DB_PASSWORD:defaultValue}` — default dene ke liye (but secrets ka default nahi hona chahiye prod mein).

---

### Pitfall 5: Profile layering misunderstanding

Common misconception: "profile file base ko **replace** karti hai"

**Galat.** Profile file base pe **layer** hoti hai (merge). Base ki jo properties profile file mein nahi hain, wo bhi final Environment mein present rehti hain.

Example:
```properties
# application.properties
server.port=8082
spring.application.name=catalog-service
logging.level.root=INFO

# application-dev.properties
logging.level.com.commerce.catalog=DEBUG
```

Dev profile active hone pe final Environment:
- `server.port=8082` (from base, unchanged)
- `spring.application.name=catalog-service` (from base, unchanged)
- `logging.level.root=INFO` (from base, unchanged)
- `logging.level.com.commerce.catalog=DEBUG` (from dev, added)

**Not** "sab base ki properties gayab ho gayi, dev file ki hi aa gayi."

---

## Part F — Advanced: `application.yml` vs `.properties`

Boot dono support karta hai. YAML version:
```yaml
# application.yml
spring:
  application:
    name: catalog-service
  profiles:
    active: dev
server:
  port: 8082
---
# Profile-specific section in SAME file (--- separator)
spring:
  config:
    activate:
      on-profile: prod
logging:
  level:
    root: WARN
```

**Pros of YAML:** hierarchical, DRY (`spring.datasource.*` ko `spring: datasource:` under group kar sakte), multi-doc separator se ek file mein multiple profiles.

**Cons of YAML:** whitespace-sensitive (galat indentation = silent bug), harder to grep, tools (git diff) mein less friendly.

**We use `.properties` because:** flat structure easier to grep, env-var-like syntax, familiarity. Both are equally valid.

---

## Part G — `@Value` vs `@ConfigurationProperties` (teaser for later MTs)

Yeh advanced topic hai, MT me abhi use nahi karoge, but SDE2 interview filter hai:

### `@Value` — simple one-liner injection
```java
@Service
public class OrderService {
    @Value("${order.max-items:10}")   // default value syntax
    private int maxItems;
}
```
**When:** single property injection, quick one-off.
**Downsides:** no type safety, no validation, no IDE autocomplete, scattered across code.

### `@ConfigurationProperties` — type-safe group injection
```java
@ConfigurationProperties(prefix = "order")
public record OrderProperties(
    int maxItems,
    Duration timeout,
    List<String> allowedCategories
) {}
```
**When:** related properties group, use in multiple places.
**Benefits:** type safety, validation (`@Validated`), IDE support, refactor-friendly.

Identity-service mein `JwtProperties` already is kaafi well-written `@ConfigurationProperties` example — padh lena reference ke liye.

---

## Quick revision checklist

- [ ] Profile-based config: base (`application.properties`) + per-profile (`application-{profile}.properties`)
- [ ] Profile file **overrides** base (same key = profile wins)
- [ ] Multiple profiles activate kar sakte hain — comma-separated
- [ ] Property key hamesha `spring.profiles.active` (plural)
- [ ] Spring silent on unknown keys → typos silently ignored
- [ ] Priority order: CLI args > env vars > system properties > profile file > base file > @PropertySource > defaults
- [ ] 12-Factor App principle #3: config in environment, not code
- [ ] Relaxed binding: `server.port` == `SERVER_PORT` env var
- [ ] Dev defaults, prod overrides via env vars
- [ ] 3 profile activation mechanisms: properties file, CLI arg, env var
- [ ] Profile file mein `spring.profiles.active` kabhi mat likho (chicken-and-egg)
- [ ] Dev-specific stuff dev file mein, base file mein nahi (whack-a-mole anti-pattern)
- [ ] Secrets env vars se (`${DB_PASSWORD}`), never hardcoded

---

## Source session

- Session date: 2026-11-26
- MT: product-service MT2 (config layering)
- Files built: `product-service/src/main/resources/application.properties`, `application-dev.properties`, `application-prod.properties`
- Related MASTER_PLAN entry: Phase 1, MT2 ✅
- Related revision note: [MT1 project scaffolding](MT1_project_scaffolding.md)
