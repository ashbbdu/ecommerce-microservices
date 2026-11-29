# Build-Along Tutorials — Identity Service

> **Goal:** read these files in order and build the entire identity-service **without looking at the finished code**. Each tutorial gives you specs, then progressive hints, then the full code + line-by-line explanation only after you attempt the task yourself.

---

## How to use

Each tutorial has the same shape:

1. **Context** — where we are in the build. What should already exist.
2. **Why we need this** — the problem being solved.
3. **Core concepts** — theory you must grok before coding.
4. **Your task** — the spec. Build without peeking further.
5. **Progressive hints** — three tiers of help if you're stuck. Peek one tier at a time.
6. **Code reveal** — the full code.
7. **Line-by-line explanation** — every line, why it's there.
8. **Acceptance criteria** — how to know you're done.
9. **Verification** — commands to prove it works.
10. **Interview Q&A** — questions a reviewer would ask.
11. **Common pitfalls** — mistakes to avoid.

**Discipline rule:** attempt the task first. Peek hints only when truly stuck. Peek the code reveal only after writing your own version.

---

## Reading order & progress

### Phase 1 — Foundations

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT1 | [pom.xml + Maven setup](MT1_pom_setup.md) | ⏳ pending | Buildable Spring Boot 3.3.5 skeleton |
| MT2 | Config layering (`application.properties` + `JwtProperties`) | ⏳ pending | Env-aware config loading |
| MT3 | `BaseEntity` via `@MappedSuperclass` | ⏳ pending | DRY id/createdAt/updatedAt |
| MT4 | Flyway V1 migration | ⏳ pending | `users` table + migration lifecycle |
| MT5 | `common/` layer (exceptions, DTOs, GlobalExceptionHandler) | ⏳ pending | Standardized error envelope |

### Phase 2 — User + Auth happy path

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT6 | `UserEntity` | ⏳ pending | JPA mapping |
| MT7 | `UserRepository` | ⏳ pending | Derived query + `existsByEmail` |
| MT8 | DTOs as records + Jakarta validation | ⏳ pending | Validated input/output types |
| MT9 | `UserService`/`Impl` + `UserMapper` + BCrypt | ⏳ pending | Password-hashed registration |
| MT10 | `UserController.register` | ⏳ pending | First end-to-end flow (201 + Location) |
| MT11 | Minimal `SecurityConfig` | ⏳ pending | Stateless + permit auth paths |
| MT12 | `CustomUserDetails` + `CustomUserDetailsService` | ⏳ pending | Spring Security user bridge |
| MT13 | `AuthService` + `AuthController.login` | ⏳ pending | Login endpoint (no JWT yet) |

### Phase 3 — JWT branch-by-branch

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT14 | `JwtService` with generic `extractClaim` | ⏳ pending | Token signing + extraction |
| MT15 | `JwtAuthenticationFilter` skeleton | ⏳ pending | Filter registered via `addFilterBefore` |
| MT16 | 11 filter branches (a-k) | ⏳ pending | Every auth failure handled explicitly |
| MT17 | `AuthenticationEntryPoint` + `AccessDeniedHandler` | ⏳ pending | 401/403 responses properly wired |
| MT18 | `GET /me` + `@PreAuthorize` admin endpoint | ⏳ pending | Protected endpoints working |

### Phase 4 — Testing discipline (deferred to catch-up week)

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT19 | Unit tests with Mockito | ⏳ deferred | Service-layer coverage |
| MT20 | `@WebMvcTest` + MockMvc | ⏳ deferred | Controller slice tests |
| MT21 | `@DataJpaTest` + Testcontainers MySQL | ⏳ deferred | Repository tests on real DB |
| MT22 | End-to-end integration test | ⏳ deferred | Full flow with Testcontainers |

### Phase 5 — Operability (deferred to catch-up week, cross-service)

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT23 | `CorrelationIdFilter` + MDC + JSON logback | ⏳ deferred | Traceable logs across services |
| MT24 | Micrometer counters + `/actuator/prometheus` | ⏳ deferred | Scrapable metrics |
| MT25 | springdoc-openapi + `OpenApiConfig` | ⏳ deferred | Swagger UI |
| MT26 | `application-prod.properties` + env-var secrets | ⏳ deferred | Prod profile |
| MT27 | Multi-stage Dockerfile + docker-compose | ⏳ deferred | One-command boot |

### Phase 6 — Microservice citizenship

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT28 | Refresh token flow (opaque UUID + rotation) | ⏳ pending | `POST /auth/refresh` + revocable sessions |
| MT29 | Rate limiting (Bucket4j) on `/login` + `/register` | ⏳ pending | 429 on brute-force |
| MT30 | Outbox pattern + Kafka `UserRegistered` event | ⏳ deferred (Week 8) | Reliable event publishing |
| MT31 | JWKS endpoint + RS256 switch | ⏳ pending | Public key distribution |

---

## Legend

- ⏳ **pending** — tutorial not yet written, but the feature exists in shipped code. Backfill in progress.
- ⏳ **deferred** — feature deferred to a later week per project schedule. Tutorial exists as a placeholder; write when the feature is actually built.
- ✅ **done** — tutorial written and verified against shipped code.

---

## Companion references

- [TEMPLATE.md](TEMPLATE.md) — the structural template every tutorial follows.
- `../MASTER_PLAN.md` — the project roadmap (what we're building and why).
- `../notes/` — short reference notes (concept + Q&A only, no build-along structure).
- `../DEFERRED_ITEMS.md` — tracker for deferred work.

---

## For future sessions

- Tutorials are written one at a time (or in small batches). Progress is tracked in the status table above.
- Order of production: MT1 → MT2 → ... → MT31. Don't jump — each tutorial assumes previous ones are complete.
- When a new MT is shipped, write its tutorial **the same session** while context is fresh.
- Backfill tutorials for already-shipped MTs happen in dedicated sessions when the user requests them.
