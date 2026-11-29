---
name: MASTER PLAN — E-commerce Microservices SDE2 Prep
description: Living master document. The single source of truth for the user's SDE2 prep via e-commerce microservices build. Mirrors the task-management.zip style. Updated every session.
type: project
originSessionId: 35de6032-fd63-40f7-a218-a2d6f1ee7c8e
---
# E-Commerce Microservices — SDE2 Prep Master Plan

**Last updated:** 2026-11-26 (scope expansion: added Razorpay, WebSocket/Socket.io, WebRTC, 7 SDE2 Spring-depth drills. Catalog nuked and in rebuild.)
**Target completion (core services + real-time + portfolio):** 2027-02-10 (7-service core + real-time stack + integration)
**Gap-plug + retrofit (SDE2 depth topics):** 2027-02-11 → 2027-04-11
**Prep end + interview start:** **April 12, 2027** (slipped 11 days from original April 1 to absorb added scope; ~5 days of real buffer remain)
**Extensions (services beyond Notifications):** deprioritized — only during interview phase if needed

---

## 1. Who / What / When

- **User:** backend engineer preparing for SDE2 roles (Product + Service/Consulting).
- **Scope they chose:** Spring Boot + microservices + related tech only. DSA / system design theory handled elsewhere.
- **Time budget:** 2–2.5 h/day focused on Spring Boot.
- **Hard deadline:** interview-ready by **2026-12-31**.
- **Mentor loop:** micro-task pace — I teach one concept + give one small coding task → they code it themselves → I review at SDE2 bar → they iterate → next micro-task.
- **Rule:** I do **not** pre-emptively edit their source files. Diagnosing bugs + pointing to the fix is fine; they apply it.

---

## 2. Services roster

### Core 7 + Real-time stack (Oct 19 2026 – Feb 10 2027)
1. **Identity & Access** ✅ mostly complete (Phase 4+5+6 close-out in Catch-up Week)
2. **Product Catalog** ← **currently rebuilding (2026-11-26)**
3. **API Gateway**
4. **Inventory**
5. **Cart**
6. **Order** (Kafka + outbox + saga orchestration)
7. **Payment** (+ **Razorpay integration** — webhook, signature verify, idempotency)
8. **Notifications** — promoted from extensions; delivers the real-time stack:
   - **WebSocket + STOMP + Socket.io** (multi-instance via Redis pub/sub)
   - **WebRTC signaling** (SDP/ICE over WS; STUN/TURN notes)

### Gap-plug + retrofit (Feb 11 – Apr 11 2027)
After the core + real-time stack ships, Feb 11 → Apr 11 is dedicated to SDE2-depth topics the project does not naturally force. Each topic is **learned in isolation, then retrofitted into the existing services** so the project itself becomes the artifact that proves the depth.

See Section 4b for the week-by-week breakdown.

### Extensions (post-interview-start, April 2027 onward)
9. Shipping
10. Promotions
11. Reviews
12. Wishlist
13. Admin & Analytics

Extensions are CRUD variants of what's already learned. **Deprioritized** — only pick up if interviews aren't landing or a specific extension gives us a chance to practice a gap-plug concept on new code.

---

## 3. Style reference

**File:** `/Users/ashishsrivastava/Documents/Personal/task-management.zip` (extracted to `/tmp/tm-ref/task-management/` on 2026-10-19).

Mirror its idioms (package-by-feature, `interface Xxx` + `XxxImpl`, inline `toResponse`, `GlobalExceptionHandler` 400/404/409/403, branch-rich JWT filter with shared `writeUnauthorized`, Flyway `V1__…`, `PageResponse<T>`, Specifications, sort-field whitelist, `@PreAuthorize`). Full details in `reference_task_management.md`.

### Improvements over the reference (deliberate upgrades for SDE2)
- `BaseEntity` with `@MappedSuperclass` for `id/createdAt/updatedAt` (DRY).
- `UserMapper` bean, not inline `toResponse`.
- `JwtProperties` via `@ConfigurationProperties` (typed config, not raw `@Value`).
- `CorrelationIdFilter` + MDC for observability.
- `JwtAuthenticationFilter` **not** `@Component` — one registration path only.
- DTOs as `record`s where appropriate (Java 21).
- Testcontainers for integration tests (real MySQL, not H2).
- springdoc-openapi for contracts.
- Externalized secrets via env vars + Spring profiles.

### Correction to earlier reviews
- Jackson 3 lives in `tools.jackson.*` (Spring Boot 4.x only). We are pinned to **Spring Boot 3.3.5**, so Jackson 2 under `com.fasterxml.jackson.*` is correct.

---

## 4. The revised schedule (REVISED 2026-11-26 — scope expansion)

**Why revised again:** User asked for 7 SDE2 Spring-depth drills + Razorpay integration + Socket.io/WebSocket + WebRTC signaling. Interview start slipped from Apr 1 → **Apr 12, 2027** (11 days). All original gap-plug topics retained. Catalog deleted on 2026-11-26 and in rebuild.

### Work already done (frozen)
| Week | Dates | Focus | Status |
|---|---|---|---|
| 1 | Oct 20–26 | Identity: foundations + user + register | ✅ |
| 2 | Oct 27–Nov 2 | Identity: Security + JWT branch-by-branch | ✅ |
| 3 | Nov 3–9 | Identity: Phase 6 — refresh tokens + RS256 | MT28 ✅; MT31 partial |
| 4 | Nov 10–16 | Revision series L1-L7 + first catalog attempt | Revision ✅; catalog nuked |
| 5a | Nov 17–25 | Catalog first rebuild attempt (reached ~MT5) | Deleted 2026-11-26 |

### Forward schedule (locked 2026-11-26)
| # | Dates | Service / Topic | New concepts + folded-in drills |
|---|---|---|---|
| **1** | **2026-11-26 → 2026-12-02** | **Catalog service** (full rebuild) | Specifications, pagination, JWT verification via JWKS. Full teach-mode (one-time; from inventory onward user leads). |
| **2** | 2026-12-03 → 2026-12-09 | **API Gateway** | Spring Cloud Gateway, JWT propagation, **CORS**, **OAuth2 flows (authorization code + PKCE)** |
| **Catch-up** | 2026-12-10 → 2026-12-20 (~1.5w) | Identity Phase 4+5+6 close-out | Tests (MT19-22), observability (MT23-27), rate limit (MT29), outbox (MT30), JWKS rebuild (MT31). **+ N+1 problem drill + retrofit on identity/catalog** |
| **3** | 2026-12-21 → 2026-12-27 | **Inventory** (first user-led service) | Pessimistic `SELECT … FOR UPDATE`, optimistic `@Version`, concurrency load tests |
| **4** | 2026-12-28 → 2027-01-03 | **Cart** | Spring Data Redis, TTL, cache-aside. **+ Cache stampede / thundering herd / mutex / probabilistic refresh drill** |
| **5** | 2027-01-04 → 2027-01-10 | **Order Part 1** | Kafka, outbox pattern, event publishing, OpenFeign. **+ `@Transactional` propagation/isolation drill**, **+ Kafka depth drill (consumer rebalance, exactly-once, idempotent producer, DLQ)** |
| **6** | 2027-01-11 → 2027-01-20 (10d) | **Order Part 2 + Payment + Razorpay** | Saga orchestration, idempotency keys, Resilience4j. **Razorpay integration (create order → checkout → webhook → signature verify → idempotent update)**. **+ Saga choreography vs orchestration tradeoffs drill** |
| **7** | 2027-01-21 → 2027-01-27 | **Notifications: WebSocket + Socket.io** | STOMP over WS, `spring-boot-starter-websocket`, `netty-socketio`, **Redis pub/sub for multi-instance scaling**, broker patterns |
| **8** | 2027-01-28 → 2027-02-03 | **Notifications: WebRTC signaling** | SDP offer/answer over WebSocket, ICE candidate relay, STUN basics, TURN (coturn) config notes |
| **9** | 2027-02-04 → 2027-02-10 | **System integration + portfolio polish** | docker-compose: all services + MySQL + Redis + Kafka + Prometheus + Grafana + Jaeger. Aggregated OpenAPI. Top-level README. Architecture diagrams. |

### Risk cuts (in priority order if we fall behind)
1. **Phase 8** — if behind, drop WebRTC to post-interview-start work. Keep WebSocket/Socket.io (lower complexity, same portfolio value).
2. **Phase 6** — if Razorpay is behind, ship with mocked gateway; retrofit Razorpay during interview month if time.
3. **Catch-up Week** — if behind, defer identity MT25 (springdoc-openapi) and MT30 (outbox) to gap-plug.
4. **Gap-plug Week 3 (WebFlux)** — least-asked at mid-tier SDE2 bar; sacrificeable before anything else.
5. **Gap-plug Week 7 (K8s Part 2)** — Helm + HPA is sacrificeable; keep K8s Part 1 basics.

### If ahead
- Add Shipping or Reviews as a 9th service (CRUD practice on real-time patterns).
- Add gRPC alternative to one Feign call (modern bonus).

### 🔔 Week 10 reteach checklist (user asked explicitly)

When Week 10 integration starts, **reteach these concepts** before touching docker-compose. User flagged they built them in isolation (MT23-24, phases 5-6) and wants a refresher when the "aha" moment arrives:

1. **Pull-based scraping model** — Prometheus pulls from `/actuator/prometheus` every 15s. Service holds in-memory snapshot; Prometheus stores history.
2. **Counter reset handling** — PromQL `rate()` and `increase()` are restart-aware. Counters reset on service restart; history preserved in Prometheus.
3. **Time-series database basics** — `(timestamp, value)` pairs. Default 15-day retention. Thanos/Mimir for long-term.
4. **Multiple instances in prod** — each pod scraped separately, labels distinguish them (`{instance="pod-1"}`). `sum()` aggregates across.
5. **Correlation IDs across services** — MT23's filter already propagates `X-Correlation-Id`. Week 5 Gateway sets it; downstream services inherit. Jaeger visualizes it as a waterfall across services.
6. **Logs vs metrics vs traces** — three complementary observability signals:
   - Logs = "what happened in request X" (forensic).
   - Metrics = "how often does X happen" (aggregate/alertable).
   - Traces = "where did time go for request X across services" (performance).
7. **Grafana dashboard patterns** — the standard panels: request rate, error rate, latency (p50/p95/p99), per-endpoint breakdown. Golden Signals (SRE book).
8. **Alertmanager** — PromQL expressions trigger alerts. Example: `rate(auth_login_failures_total[5m]) > 10`.

Open the user's existing notes for extra context during the Week 10 reteach:
- `notes/MT23_*` (correlation IDs + MDC + JSON logs)
- Still-to-write note for MT24 (counters) — pending; add retroactively when Phase 5 wraps.

Also show the user:
- `curl prometheus:9090` to query raw time-series data.
- `curl prometheus:9090/api/v1/query?query=...` for programmatic access.
- Grafana's time-range picker and how it translates to PromQL internally.

---

## 4a. Parallel tracks (DSA + System Design)

These are **not in the Spring Boot time budget**. They run alongside.

| Track | Start | Daily budget | Target by Apr 11 2027 |
|---|---|---|---|
| **DSA** | **Oct 20 2026** | 45 min/day Oct–Jan, 2h/day Feb–Apr | 200–250 LeetCode problems; pattern-fluent on mediums, 20-30% hards |
| **System Design** | Feb 11 2027 (gap-plug start) | 1h/day | 20–25 case studies worked end-to-end; DDIA skimmed; comfortable whiteboarding a 3-5 service system |
| **Mock interviews** | Mar 15 2027 | 2–3 per week | 8+ mocks before first real interview |

**Why DSA starts now:** cold-starting DSA in Feb gives only 2 months → tier-2 floor. Starting now at 45 min/day (scroll-time trade, not study-time trade) adds ~60 problems before gap-plug push, then full push Feb–Apr lands at tier-1 floor.

**Interview cycle:** first real interviews **April 12, 2027**. Offers expected May–July 2027 (peak Indian hiring).

---

## 4b. Gap-plug + retrofit schedule (Feb 11 – Apr 11 2027)

Each week = **learn the concept in a scratch sandbox → retrofit into one or more services → write up what we learned (interview-answer form)**. The write-up is the deliverable; the retrofit is the proof.

| # | Dates | Topic | Concepts | Retrofit target |
|---|---|---|---|---|
| **GP1** | Feb 11–21 (10d — expanded) | Spring internals deep-dive + events + async + virtual threads | `BeanPostProcessor`, `BeanFactoryPostProcessor`, `@Conditional*`, custom `@EnableXxx`, `spring.factories` / `AutoConfiguration.imports`, how `@SpringBootApplication` boots step-by-step. **`ApplicationEventPublisher` + `@EventListener` + `@TransactionalEventListener`. `@Async` + `ThreadPoolTaskExecutor` sizing. Java 21 virtual threads (`Thread.ofVirtual()`, when to use vs platform).** | Write a tiny `identity-starter` auto-config module. Pull `JwtAuthenticationFilter` + `JwtProperties` into it so other services import it as a starter. Migrate one `@Async` call to a virtual-thread executor and compare. |
| **GP2** | Feb 22–28 | JVM / GC / pool tuning | HikariCP sizing math, connection leak detection, GC logs (G1 vs ZGC), heap dump reading with VisualVM/async-profiler, thread dumps | Load-test Inventory service. Right-size Hikari pool. Capture before/after GC logs. Document methodology. |
| **GP3** | Mar 1–7 | Reactive stack (WebFlux + R2DBC) | Mono/Flux, backpressure, scheduler types, R2DBC vs JDBC, when NOT to use reactive | Rewrite one small service in WebFlux — a tiny read-only "search" facade over Catalog. Keep MVC version for comparison. |
| **GP4** | Mar 8–14 | Service discovery + Config | Eureka client/server, Consul, Spring Cloud Config server, `@RefreshScope`, encrypted properties | Add Eureka server + register all services. Move `application-*.properties` to a Spring Cloud Config server backed by a git repo. |
| **GP5** | Mar 15–21 | CI/CD | GitHub Actions matrix build, Testcontainers in CI, docker image build + push to GHCR, cache strategies, branch protection | One `.github/workflows/ci.yml` per service: build, test with Testcontainers, publish image to GHCR on main. |
| **GP6** | Mar 22–28 | Kubernetes (part 1 — basics) | Pods, Deployments, Services, ConfigMaps, Secrets, probes, resource requests/limits, `kubectl` fluency, minikube/kind locally | Write k8s manifests for Identity + MySQL. Run the stack on kind. Prove probes gate traffic. |
| **GP7** | Mar 29–Apr 4 | Kubernetes (part 2 — production shape) | Ingress, HPA (CPU + custom metrics via Prometheus adapter), PodDisruptionBudget, rolling updates, init containers, Jobs, Helm charts | Helm-chart all services. Ingress + HPA on Catalog + Inventory. Chaos test: `kubectl delete pod` during a saga, prove idempotency holds. |
| **GP8** | Apr 5–11 | Production debugging stories + portfolio polish | 4-5 "what if X breaks" scenarios, STAR-format answers. README + architecture diagram + one-pager per service. | War-story write-ups + interview-ready portfolio repo. |

### Rule for gap-plug weeks
- **Learn → retrofit → write up.** Skipping the retrofit means the knowledge stays theoretical and will leak out of interviews.
- The **write-up is interview-answer shaped**: "Q: how would you tune HikariCP? A: here's the formula, here's what I measured on Inventory, here's what I'd change in prod."

---

## 4c. SDE2 Spring-depth drills folded into service weeks (added 2026-11-26)

These are **oral drills + minimal retrofits**, not standalone weeks. Each is scheduled into the natural service week where the topic lands. Non-negotiable — skipping any of these leaves a documented SDE2-interview gap.

| # | Topic | Scheduled into | What it looks like |
|---|---|---|---|
| D1 | **CORS + OAuth2 flows (auth code + PKCE)** | Gateway Week (2026-12-03 → 12-09) | Teach CORS preflight mechanics + wire a real CORS config on Gateway. Teach OAuth2 code/PKCE as oral drill with a diagram — no full IdP build. |
| D2 | **N+1 problem + Hibernate pitfalls** | Catch-up Week (2026-12-10 → 12-20) | Deliberately introduce an N+1 in identity or catalog, prove it with SQL logs / p6spy, fix with `JOIN FETCH` + `@EntityGraph`. Write interview-answer note. |
| D3 | **Cache stampede / mutex / probabilistic refresh** | Cart Week (2026-12-28 → 01-03) | Oral drill on thundering herd. Implement one of: mutex via Redis `SETNX`, probabilistic early expiration, or stale-while-revalidate. Write-up with "what Netflix uses" framing. |
| D4 | **`@Transactional` propagation + isolation** | Order Part 1 (2027-01-04 → 01-10) | Teach REQUIRED vs REQUIRES_NEW vs NESTED using order-create → event-publish as the example. Demonstrate the self-invocation trap live. |
| D5 | **Kafka depth — rebalance, exactly-once, idempotent producer, DLQ** | Order Part 1 (2027-01-04 → 01-10) | Beyond "we used Kafka" — configure `enable.idempotence=true`, set a consumer group and simulate rebalance by killing a consumer. Implement a DLQ topic + poison-message handler. |
| D6 | **Saga choreography vs orchestration tradeoffs** | Payment Week (2027-01-11 → 01-20) | We're building orchestration; teach choreography as a diagram + interview answer. "When would you use each" matrix. |
| D7 | *(Spring events + `@Async` + virtual threads)* | **Moved** to gap-plug GP1 (Feb 11–21) — see Section 4b | Expanded Spring internals week covers this; retrofit by migrating one `@Async` call to virtual-thread executor. |

**Rule:** Each drill produces a short note under `docs/claude/drills/Dn_<topic>.md` with: concept, demo code, interview Q&A, pitfalls. These notes are the drill's deliverable — not optional.

---

---

## 5. Identity-service: build order (micro-tasks)

### Phase 1 — Foundations
- [x] **MT1** — Rewrite `pom.xml` (Spring Boot 3.3.5, Jackson 2 world, no preview starters). ✅ 2026-10-19
- [x] **MT2** — Config layering: `application.properties` + `application-dev.properties`, `JwtProperties` via `@ConfigurationProperties`. ✅ 2026-10-19
- [x] **MT3** — `BaseEntity` via `@MappedSuperclass` (id + createdAt + updatedAt). ✅ 2026-10-19
- [x] **MT4** — Clean Flyway V1 migration (already exists, verify + reset DB). ✅ 2026-10-19
- [x] **MT5** — `common/`: `BusinessException`, `ResourceNotFoundException`, `ResourceAlreadyExistsException`; `ErrorResponse`, `PageResponse`; `GlobalExceptionHandler`. ✅ 2026-10-20 (dropped `ApiResponse` — HTTP status + raw payload is cleaner)

### Phase 2 — User + Auth happy path
- [x] **MT6** — `UserEntity` extending `BaseEntity`. ✅ 2026-10-20
- [x] **MT7** — `UserRepository` with `existsByEmail`. ✅ 2026-10-20
- [x] **MT8** — DTOs as records: `CreateUserRequest`, `UserResponse`; Jakarta validation. ✅ 2026-10-20
- [x] **MT9** — `UserService` / `UserServiceImpl` + `UserMapper` bean + BCrypt. ✅ 2026-10-20
- [x] **MT10** — `UserController` with register endpoint; `ResponseEntity`, `ServletUriComponentsBuilder` for `Location`. ✅ 2026-10-20 (first end-to-end flow working: curl POST → 201 Created with Location header → user in MySQL)
- [x] **MT11** — Minimal `SecurityConfig`: stateless, `permitAll` on `/api/v1/auth/**` + `POST /api/v1/users` + `/actuator/health`. ✅ 2026-10-20
- [x] **MT12** — `CustomUserDetails` + `CustomUserDetailsService`. ✅ 2026-10-21
- [x] **MT13** — `AuthService`, `AuthServiceImpl` using `AuthenticationManager`; `AuthController.login`. ✅ 2026-10-21

### Phase 3 — JWT (branch-by-branch, mirror task-management)
- [x] **MT14** — `JwtService` wired to `JwtProperties`. ✅ 2026-10-22 (Option B — generic `extractClaim` + intent-named wrappers)
- [x] **MT15** — `JwtAuthenticationFilter` skeleton; register via `addFilterBefore`, **no `@Component`**. ✅ 2026-10-22 (Path A chosen: filter not a bean, constructed in SecurityConfig; also built `SecurityErrorResponseWriter` as `@Component`. Took three review iterations — see PHASE_3 doc for lessons)
- [x] **MT16a** — Null / blank Authorization header → pass through. ✅ 2026-10-22
- [x] **MT16b** — "Bearer" alone / empty token → 401 "Empty Bearer token". ✅ 2026-10-22
- [x] **MT16c** — Non-Bearer scheme → 401 "Unsupported Authorization scheme". ✅ 2026-10-22
- [x] **MT16d** — Catch `ExpiredJwtException` → 401 "Token Expired". ✅ 2026-10-22
- [x] **MT16e** — Catch `JwtException` / `IllegalArgumentException` → 401 "Invalid Token". ✅ 2026-10-22
- [x] **MT16f** — Subject null/blank → 401 "Invalid JWT subject". ✅ 2026-10-22
- [x] **MT16g** — Expiration policy check (null-exp defense) → 401. ✅ 2026-10-22
- [x] **MT16h** — Catch `UsernameNotFoundException` → 401 "User not found". ✅ 2026-10-22
- [x] **MT16i** — Account-status checks → 401 account message. ✅ 2026-10-22
- [x] **MT16j** — Subject vs `user.getUsername()` cross-check → 401. ✅ 2026-10-22
- [x] **MT16k** — Happy path: set `SecurityContext` + chain. ✅ 2026-10-23 (+ LoginResponse refactor: login now returns `{accessToken, user fields}` so the token can actually be used)
- [x] **MT17** — Wire `CustomAuthenticationEntryPoint` (401) + `CustomAccessDeniedHandler` (403) in `SecurityConfig`. ✅ 2026-10-24
- [x] **MT18** — `GET /api/v1/users/me` with `@AuthenticationPrincipal`; admin-only approve endpoint with `@PreAuthorize`. ✅ 2026-10-24 (+ added AccessDeniedException handler in GlobalExceptionHandler; fixed BadCredentials + Disabled messages for clean UX)

### Phase 4 — Testing discipline
- [ ] **MT19** — Unit tests for `UserServiceImpl`, `AuthServiceImpl` (Mockito).
- [ ] **MT20** — `@WebMvcTest` for `AuthController` with `MockMvc` + `jsonPath`.
- [ ] **MT21** — `@DataJpaTest` for `UserRepository` with Testcontainers MySQL.
- [ ] **MT22** — End-to-end integration test with Testcontainers (register → login → `/me` → bad token).

### Phase 5 — Operability
- [ ] **MT23** — `CorrelationIdFilter` + MDC + JSON logback.
- [ ] **MT24** — Micrometer counters: `auth.login.attempts`, `auth.login.failures`, `auth.register.success`. `/actuator/prometheus`.
- [ ] **MT25** — springdoc-openapi; `OpenApiConfig`; annotate controllers.
- [ ] **MT26** — Spring profiles: `application-dev.properties`, `application-prod.properties` with env-var secrets.
- [ ] **MT27** — Multi-stage Dockerfile + docker-compose with MySQL. One-command boot.

### Phase 6 — Microservice citizenship (if time, else push to Week 10 integration)
- [x] **MT28** — Refresh token flow. ✅ 2026-10-31 (opaque UUID + SHA-256 hash + rotation + DB-backed revocation; theory note at `docs/claude/notes/MT28_refresh_tokens.md`)
- [ ] **MT29** — Rate limiting on `/login` and `/register`. **🚦 DEFERRED 2026-10-31** — user prioritized cross-service work (Catalog). Return post-Catalog, likely folded into Catch-up Week.
- [ ] **MT30** — Publish `UserRegistered` event via outbox pattern.
- [~] **MT31** — PARTIAL. RS256 switch done ✅ 2026-10-30 (private/public key loading, signing with RS256, kid header). JWKS controller + SecurityConfig permit REMOVED 2026-11-13 — to be rebuilt when revisiting. `JwtService.getPublicKey()` + `getKeyId()` methods remain (currently unused but harmless).

---

## 6. Current state (as of 2026-10-19 end-of-session)

### Repo state
- All Java sources deleted except `IdentityServiceApplication.java`.
- `src/main/resources/application.properties` — needs rewrite in MT2.
- `src/main/resources/db/migration/V1__create_users_table.sql` — kept.
- `V2__create_test_table.sql` — deleted.
- `pom.xml` — needs rewrite in MT1 (still has Spring Boot 4.1.1 preview, wrong starter names).
- Default `IdentityServiceApplicationTests.contextLoads()` — kept as smoke test.

### DB state
- User instructed to run: `DROP DATABASE IF EXISTS identity; CREATE DATABASE identity CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;` before next boot.

### Decisions locked
- Spring Boot: **3.3.5 LTS** (Jackson 2 world).
- Java: 21.
- Scope: 6 core services by Dec 31; extensions (7-12) in Jan 2027.
- Pace: micro-task.
- Reviews: evaluate shipped code only, not missing features.

### Immediate next action for the user
**Micro-task MT19** — Unit tests (Mockito) for `UserServiceImpl` + `AuthServiceImpl` + `JwtService`. No Spring context, no DB. Register happy + duplicate, login happy, JWT roundtrip + expired + tampered. Target: ~15-20 tests across the three classes.

### Immediate next action for me (on their "done")
Review MT19 (SDE2 bar — Mockito strict stubbing, @Mock vs @MockBean, when verify() vs when(), AssertJ fluent assertions, test naming). Then teach MT20 (@WebMvcTest for controllers).

---

## 7. Session log

### 2026-11-26 (scope expansion + catalog nuke)
- **Catalog deleted.** Full `product-service/` directory removed. Rebuild starts same day. Docs under `docs_product/claude/` kept. DB `catalog` to be dropped by user before rebuild boot.
- **Scope expansion locked:** added Razorpay integration (Payment), WebSocket + Socket.io (new Notifications service), WebRTC signaling (new Notifications phase 2), and 7 SDE2 Spring-depth drills (see Section 4c).
- **Schedule revised:** interview start slipped Apr 1 → **Apr 12, 2027** (11 days). All original gap-plug topics retained. Notifications promoted from extensions to core. Services roster is now 8 (Identity, Catalog, Gateway, Inventory, Cart, Order, Payment, Notifications).
- **Delay vs original (Oct 19) plan:** ~2.5 weeks behind (1 week absorbed in Nov 14 revision + ~1.5 weeks now from catalog redo + scope add).
- **Teach-mode override (one-time):** catalog rebuild is **full teaching mode** — I write + explain code. From inventory onward (2026-12-21), revert to strict mentor-contract: concept → user codes → I review. See memory `feedback_catalog_teach_mode.md`.
- **Current micro-task:** Catalog MT1 — project scaffolding. Awaiting user go-ahead to create files.

### 2026-10-19 (Session 4 — same day)
- **MT1 complete.** Pom rewritten: SB 3.3.5 LTS, `spring-boot-starter-web`, collapsed test starters to `spring-boot-starter-test`, flyway groupId `org.flywaydb`, jjwt 0.13.0 via `${jjwt.version}` property. MySQL + jjwt-impl/jackson at `runtime` scope. Lombok `optional=true` + `annotationProcessorPaths`. Added Maven wrapper via `mvn wrapper:wrapper`. Build green, app boots on 8080.
- Lesson for user: Maven lifecycle (clean/package/install/verify), fat JAR via `spring-boot-maven-plugin`, `-DskipTests` vs `-Dmaven.test.skip=true`, scope table.
- Lesson for me: verify version existence against Maven Central before claiming "doesn't exist" — I was wrong about 0.13.0 (my cutoff Jan 2026; 0.13.0 released Aug 2025).

### 2026-10-19 (Session 3 — same day)
- User set **interview start date: April 1, 2027** (5.5 months prep).
- Advice: start DSA **now** at 45 min/day (not January) → reaches tier-1 floor by March 31 instead of tier-2 only.
- Added **Section 4a** for parallel DSA + System Design + Mock tracks (not in Spring budget).
- Target tier (FAANG vs tier-2 product vs service) still **undecided** — revisit after 1 month of DSA when pace signal is real.

### 2026-10-19 (Session 2 — same day)
- User asked for honest SDE2-level calibration after finishing the 6 services. Answered: solid SDE2, above-median, with 6 explicit gaps.
- User chose to **plug all 6 gaps + add Kubernetes** in January–February 2027, retrofitting learnings back into the 6 services instead of chasing extensions.
- Updated plan: added **Section 4b** (Weeks 11–19, Jan–Feb 2027) covering Spring internals, JVM/pool tuning, WebFlux/R2DBC, service discovery + Config server, CI/CD (GitHub Actions), Kubernetes (2 weeks), debugging-stories synthesis, portfolio polish.
- Extensions (services 7-12) **deprioritized to March 2027 onward**.

### 2026-10-19 (Session 1)
- Reviewed existing identity-service → called it ~5.5/10 for SDE2, then ~7/10 when scored on shipped-only.
- Diagnosed empty `doFilterInternal` as root cause of blank 200s.
- Established mentor contract + micro-task cadence.
- User provided `task-management.zip` as style reference.
- Corrected my own earlier error (the `tools.jackson.*` import was correct for Spring Boot 4; non-issue on 3.3.x).
- Scoped work: 6 core services by Dec 31; extensions deferred to Jan 2027.
- Deleted all Java except `IdentityServiceApplication.java`; dropped `V2__create_test_table.sql`.
- Current micro-task: **MT1 — pom.xml rewrite**.

---

## 8. Rules for this file

- This file is the **single source of truth** for the plan + progress.
- Update at the **end of every session** with: what we did, what shifted in the plan, what's current, what's next.
- When a micro-task completes, flip `[ ]` → `[x]` and add a one-line summary of the lesson in Session log.
- When plan changes (dates slip, scope cuts, risk flags fire), amend Section 4 and note the reason in Session log.
- Keep micro-tasks small enough to fit one 1-2h sitting. If a task is too big, split it before starting.
