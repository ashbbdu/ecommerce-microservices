# MT26 — Production Profile + Env-Var Secrets (Hinglish)

> **Status:** ✅ Complete (2026-12-06) — Fourth MT of Phase 5 (Operability)

## Scope

12-Factor App Config principle implementation. Externalize all secrets + environment-varying values via `${ENV_VAR}` placeholders. Production hardening (disable Swagger, minimize Actuator, hide health details). Document required env vars for ops team. Local workflow via `source .env` pattern.

## Files

- **MODIFY** `application.properties` — `server.port` and `spring.profiles.active` made configurable with defaults
- **MODIFY** `application-dev.properties` — added warning header (dev secrets stay hardcoded for local speed)
- **REWRITE** `application-prod.properties` — placeholder-only secrets, inline env var documentation, hardening overrides
- **NEW** `.env` — local prod-mode secrets (git-ignored)
- **NEW** `.env.example` — template documenting required/optional vars (committed to git)
- **MODIFY** `.gitignore` — added `.env` + `.env.*` patterns

## Concepts introduced

### 1. **12-Factor App Config principle (#3)**
> *"Store config in the environment. The twelve-factor app stores config in environment variables (env vars)."*

Same artifact runs across dev/staging/prod; only env vars differ. Secrets never in source control. Config change = restart, not rebuild.

### 2. **Spring Boot placeholder syntax**
```properties
# With default (non-secrets)
server.port=${SERVER_PORT:8081}

# Without default (secrets — fail-fast on missing)
jwt.secret=${JWT_SECRET}
```
Colon separates var name from default. Missing + no default → startup crashes with `Could not resolve placeholder` error (desired for secrets — catch config errors at deploy time, not first request).

### 3. **Profile layering + precedence**
```
Base: application.properties (common)
  → application-{profile}.properties (profile-specific overrides)
  → Environment variables (override properties files)
  → Command-line args (highest priority)
```

### 4. **Production hardening overrides**
Prod profile explicitly:
- `springdoc.swagger-ui.enabled=false` — API surface enumeration + resource consumption
- `springdoc.api-docs.enabled=false` — machine-readable spec disabled too
- `management.endpoints.web.exposure.include=health,prometheus` — removed `/env` (leaks partial secrets), `/loggers` (allows runtime log level manipulation), `/metrics` (redundant with /prometheus)
- `management.endpoint.health.show-details=never` — don't expose DB/disk/other health details to anonymous calls
- `logging.level.org.hibernate=WARN` — prevents SQL query logging (PII leak in query values)

### 5. **`source .env` pattern for local workflow**
Spring Boot doesn't natively load `.env` files (unlike Node.js). Shell-level workaround:
```bash
# .env file (git-ignored)
export SPRING_PROFILES_ACTIVE=prod
export DB_PASSWORD="actual_password"
# ... etc

# Run
source .env && ./mvnw spring-boot:run
```
`export` prefix critical — without it, vars set in current shell but NOT inherited by Maven subprocess.

### 6. **`.env.example` template pattern**
- `.env` → gitignored, contains ACTUAL values
- `.env.example` → committed, shows VARIABLE NAMES + placeholder values
- New developer workflow: `cp .env.example .env` → edit with real values → `source .env`

## Code highlights

### application.properties — configurable base
```properties
server.port=${SERVER_PORT:8081}
spring.profiles.active=${SPRING_PROFILES_ACTIVE:dev}
```

### application-prod.properties — hardening + docs
```properties
# ========================================================================
# REQUIRED environment variables (startup fails if missing):
#   DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET
# OPTIONAL (with defaults):
#   SERVER_PORT, JWT_EXPIRATION, JWT_ISSUER
# ========================================================================

spring.datasource.password=${DB_PASSWORD}
jwt.secret=${JWT_SECRET}
jwt.expiration=${JWT_EXPIRATION:1h}

# Production hardening
springdoc.swagger-ui.enabled=false
springdoc.api-docs.enabled=false
management.endpoints.web.exposure.include=health,prometheus
management.endpoint.health.show-details=never
logging.level.org.hibernate=WARN
```

### .env for local prod testing
```bash
export SPRING_PROFILES_ACTIVE=prod
export DB_URL="jdbc:mysql://localhost:3306/identity_v2"
export DB_USERNAME="root"
export DB_PASSWORD="ash@Compunnel09"
export JWT_SECRET="superlongsecretcreatedforjwt_flalsdfka_..."
```

### Usage
```bash
source .env && ./mvnw spring-boot:run
```

## Testing performed

| Test | Expected | Result |
|---|---|---|
| Startup with `source .env` → profile active | `profile is active: "prod"` | ✅ |
| JSON logging format | logs in `{"@timestamp":...}` format | ✅ |
| Swagger UI disabled | `GET /swagger-ui.html` → 404 | ✅ |
| Actuator minimized | Only `health` + `prometheus` endpoints | ✅ |
| Health no details | `{"status":"UP"}` only | ✅ |
| Fail-fast on missing env var | Startup fails with `Could not resolve placeholder` | ✅ |

## Interview framing

> *"MT26 implements 12-Factor App Config principle — all environment-varying values (DB credentials, JWT secret, port, expiration) externalized via `${ENV_VAR}` placeholders. Strict distinction: secrets have NO default (fail-fast on missing env var at startup, catching config errors at deploy time rather than first user request), non-secrets have sensible defaults (`${SERVER_PORT:8081}`) for K8s/container port flexibility. Production hardening overrides: Swagger disabled (prevents API surface enumeration + resource consumption), Actuator minimized to `health` + `prometheus` (removed `/env` which leaks partial secret values, `/loggers` which allows runtime log-level changes), health details hidden (`show-details=never` prevents anonymous DB status probing), Hibernate at WARN level (prevents SQL query logging which can leak PII in query parameter values). Local dev uses `source .env` pattern — `.env` file git-ignored contains actual values, `.env.example` checked in as documentation template. Production deployment handles env vars differently — K8s via `envFrom.secretRef` from Secrets objects, AWS ECS via Secrets Manager integration, Docker Compose via `env_file:` directive. Same application binary runs everywhere; environment supplies the config. SOC2/PCI/HIPAA compliance requires secrets externalized from source — this setup satisfies that."*

## Production deployment preview (not MT26 scope)

MT27 (Docker) will build on this:
- Dockerfile builds image with NO secrets baked in
- `docker-compose.yml` uses `env_file: .env` to inject at runtime
- K8s deployment uses `envFrom: secretRef: name: identity-secrets`

## Pending hardening (deferred to Phase 9)

- Actuator endpoints behind basic auth or VPN in prod (currently publicly accessible on its minimized surface)
- Secrets rotation strategy (currently manual restart; future: Vault integration, hot-reload)
- Audit log for config access
- Encryption-at-rest for secrets in container images (currently relying on K8s Secrets encryption)

## Next

**MT27** — Multi-stage Dockerfile + docker-compose. Package app for container deployment. Docker Compose with MySQL for local full-stack testing. Preps for Phase 7 microservice integration.
