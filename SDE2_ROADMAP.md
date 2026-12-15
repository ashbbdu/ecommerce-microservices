# SDE2 Readiness Roadmap — ecommerce-microservice

> **Created:** 2026-12-13 · **Updated:** 2026-12-13 (JWKS rebuild decision)
> **Goal:** Become production-grade SDE2 (not just interview-ready) by April 30, 2027
> **Target:** Indian mid-tier product companies (~30 LPA), interviews start May 2027
> **Dual purpose:** Interview portfolio + actual SDE2 day-to-day skill coverage

---

## 📊 Executive summary

| Dimension | Value |
|---|---|
| Start date | 2026-12-13 |
| Project deadline | 2027-04-30 |
| Interview-ready milestone | 2027-03-13 (start applying here) |
| Interview start | May 2027 |
| Weekly commitment | 15h/week sustainable |
| Total capacity | 20 weeks × 15h = 300h |
| Total planned | 303h (3h over — manageable in risk mitigation) |
| Services | identity + product + order + notification + chat (5 total) |
| Infrastructure | Kafka + MySQL + Redis + Docker + K8s + Jaeger + Prometheus |

---

## 🎯 Priority tiers

| Tier | Phase | Weeks | Hours | Milestone |
|---|---|---|---|---|
| **1** | 7A Core Services | 1-10 | 156h | 5-service ecosystem (~Feb 20) |
| **1** | 7B Critical Enhancements | 11-13 | 38h | ⭐ **Interview-ready (Mar 13)** |
| **2** | 7C Real-world SDE2 | 14-15 | 21h | Ops skills + CI/CD + tracing (Mar 27) |
| **3** | 7D Cloud-native | 16-18 | 43h | Gateway + K8s deployed (Apr 17) |
| **4** | 7E AI Agent | 19 | 15h | Spring AI tool-calling demo (Apr 24) |
| **5** | 7F Interview Prep | 20 | 30h | Mocks + applications (Apr 30) |

**Mar 13 = start applying.** Interview pipeline runs 3-6 weeks → onsite rounds in Apr-May.

---

## 📅 Week-by-week overview

| Week | Dates | Phase | Deliverable |
|---|---|---|---|
| 1 | Dec 13-19 | 7A | product-service MT-P1 close + MT-P2 (CorrelationId) |
| 2 | Dec 20-26 | 7A | product-service MT-P3 (JPA Advanced — NEW) |
| 3 | Dec 27-Jan 2 | 7A | product-service MT-P4+P5 close + start order-service |
| 4 | Jan 3-9 | 7A | order-service: scaffolding + **JWKS rebuild from scratch (2nd pass)** |
| 5 | Jan 10-16 | 7A | order-service: entity, state machine, HTTP client |
| 6 | Jan 17-23 | 7A | notification-service: scaffolding + **extract shared security library** |
| 7 | Jan 24-30 | 7A | notification-service: Kafka consumer + event handlers + DLQ |
| 8 | Jan 31-Feb 6 | 7A | chat-service: WebSocket + STOMP + handshake auth |
| 9 | Feb 7-13 | 7A | chat-service: rooms + history + Kafka presence |
| 10 | Feb 14-20 | 7A | MT30 outbox + MT27 Dockerization (all services) |
| 11 | Feb 21-27 | 7B | Testcontainers tests (3-5 critical flows per service) |
| 12 | Feb 28-Mar 6 | 7B | Redis caching + Resilience4j circuit breaker |
| 13 | Mar 7-13 | 7B | Metrics enrichment + theory drill ⭐ **INTERVIEW-READY** |
| 14 | Mar 14-20 | 7C | CI/CD (GitHub Actions) + Distributed tracing (Jaeger) |
| 15 | Mar 21-27 | 7C | Zero-downtime migrations + ADRs + Load test + Feature flags + Dep scan |
| 16 | Mar 28-Apr 3 | 7D | Spring Cloud Gateway |
| 17 | Apr 4-10 | 7D | Kubernetes (manifests + minikube deploy) |
| 18 | Apr 11-17 | 7D | K8s continuation (ConfigMaps/Secrets/Ingress/HPA) |
| 19 | Apr 18-24 | 7E | AI Agent (Spring AI + 3 tools + RAG) |
| 20 | Apr 25-30 | 7F | Mocks + STAR stories + applications polish |

---

## 🎓 JWKS Learning Progression (3-pass pedagogy)

**Deliberate spaced repetition for deep internalization.**

| Service | Approach | Time | Purpose |
|---|---|---|---|
| **product-service** | Build from scratch, full teach | 8h | First exposure — learn concepts |
| **order-service** | Rebuild from scratch (same files, same teach) | 5h | Second exposure — cement pattern |
| **notification-service** | Extract shared library `commerce-security-common` | 4h | Third exposure — refactor naturally emerges |
| **chat-service** | Depend on shared library only | 0.5h | Prove abstraction works |

**Why not shared library from service #2?**
- Premature abstraction without feeling the pain
- User wrote: "lets do JWKS again from scratch the same way we did in product-service so i can learn it again and then in next service we will choose the shared one"
- By the 3rd service, DRY need is obvious and self-motivated — stronger learning

---

## 🏗️ Phase 7A — Core Services (Weeks 1-10, 156h)

### 7A.1 — product-service completion (Weeks 1-3)

**Status:** MT-P1 ~85% complete.

| MT | Scope | Hours |
|---|---|---|
| MT-P1 | Security + JWKS + role-based @PreAuthorize + exception handlers | 10h ✅ |
| MT-P2 | CorrelationIdFilter + MDC + logback | 2h |
| **MT-P3** | **Spring Data JPA Advanced (NEW)** — see detail below | **10h** |
| MT-P4 | Product CRUD polish (merged with P3) | 2h |
| MT-P5 | Integration smoke test + Swagger | 2h |
| **Subtotal** | | **26h** |

**MT-P3 Spring Data JPA Advanced breakdown:**
- 3.1 Add Category entity + @ManyToOne + Flyway V2 (1.5h)
- 3.2 Pagination + Sorting (Pageable, Page<T>, PageResponse) (1.5h)
- 3.3 @Query JPQL + native (1.5h)
- 3.4 Specifications — dynamic filter endpoint (2h)
- 3.5 Projections — interface-based + DTO-based (1h)
- 3.6 N+1 demo + @EntityGraph fix (1.5h)
- 3.7 Optimistic locking (@Version) + Pessimistic (@Lock) (1h)

### 7A.2 — order-service (Weeks 4-5, ~35h) — includes JWKS rebuild + cascade + batch-loading N+1 + Slice/Cursor pagination

**🎓 Pedagogical decisions:**
- Rebuild security stack from scratch (NOT copy-paste). Second-pass teach. User-chosen for internalization.
- **Dedicated cascade teach** — Order→OrderItem is the natural aggregate for `CascadeType.ALL` + `orphanRemoval` deep-dive. Deferred from MT-P3 (product-category is NOT a cascade-appropriate relationship).

- Scaffolding + pom + Flyway + BaseEntity (3h)
- **🔁 Security stack rebuild (JwksProperties, JwkProvider, Jwk, JwkSet, JwksException, JwtService, JwtAuthenticationFilter, SecurityConfig, SecurityErrorResponseWriter, CustomAuthenticationEntryPoint, CustomAccessDeniedHandler) — second-pass teach (5h)**
- OrderEntity + OrderItemEntity + OrderStatus state machine (4h)
- **🎓 Cascade deep teach — CascadeType.PERSIST/MERGE/REMOVE/ALL, orphanRemoval vs CascadeType.REMOVE, bidirectional @OneToMany + mappedBy, add/remove helper methods, aggregate root pattern (1h)**
- **🎓 Batch-loading N+1 fix pattern — 2-query manual IN-clause for `@OneToMany` + Pageable (user's `testProjectTaskFetchTwoQuery` reference pattern). Canonical fix when JOIN FETCH + Pageable triggers HHH000104 warning (1h)**
- **🎓 Slice<T> + Cursor-based pagination — demonstrate single-query pagination patterns for order history endpoint; natural fit since order history is typically infinite-scroll per user (1h)**
- BigDecimal pricing + validation (1h)
- Repository + Service + Mapper (3h)
- POST /orders — validates stock via HTTP to product (4h)
- GET /orders/my + /{id} + ownership check (2h)
- Admin /orders list (1h)
- Outbox event publish on order.placed (3h)
- Authorization + CorrelationId propagation on outbound (2h)
- Tests (basic happy paths) (2h)
- MT-O1 revision note (2h)

### 7A.3 — notification-service (Weeks 6-7, ~34h) — includes shared library extraction

**🎓 Pedagogical decision:** By 3rd service, DRY pain is real — extract `commerce-security-common`.

- Create `commerce-security-common` Maven module (1h)
- Move 10 security files, package-neutral (e.g., `com.commerce.common.security.*`) (2h)
- Refactor product + order to depend on shared module (1h)
- Notification-service scaffolding (2h)
- Just add dep on shared security — ZERO JWKS code to write (0.5h)
- KafkaListener setup for 3 topics (4h)
- Email + SMS mock senders (4h)
- Idempotency via event ID + processed_events table (3h)
- DLQ configuration (3h)
- Manual offset commit strategy (2h)
- Retry with exponential backoff (3h)
- Poison message isolation (3h)
- Kafka docker-compose (2h)
- Integration tests with embedded Kafka (3h)
- MT-N1 revision note (1h)

### 7A.4 — chat-service (Weeks 8-9, ~27h)

- Scaffolding + Flyway + ChatMessageEntity + ChatRoomEntity (3h)
- Depend on `commerce-security-common` — JWT handshake ready (0.5h)
- @EnableWebSocketMessageBroker + STOMP (2h)
- SockJS fallback (1h)
- HandshakeInterceptor — JWT verification during connection (4h)
- ChannelInterceptor — pre-send auth check (3h)
- SimpMessagingTemplate broadcast (3h)
- REST endpoints: GET /history, POST /rooms, POST /members (4h)
- Kafka presence events (user.online/offline) (3h)
- Mock HTML+JS client (2h)
- Scaling discussion doc (1h)
- MT-C1 revision note (0.5h)

### 7A.5 — MT30 Outbox pattern (Week 10 partial, ~17h)

- outbox_events table in identity + order (2h)
- Transactional outbox write (4h)
- OutboxRelayScheduler — @Scheduled + Kafka publish (5h)
- published_at marker for idempotency (2h)
- Publish failure handling (2h)
- Metrics + revision note (2h)

### 7A.6 — MT27 Full Dockerization (Week 10 partial, ~20h)

- Dockerfile per service (multi-stage, slim, non-root) (5h)
- docker-compose: 5 services + Kafka + MySQL + Redis (6h)
- Env var wiring + depends_on + healthchecks (3h)
- Internal network + volumes (2h)
- Full-stack smoke test (3h)
- README (1h)

---

## 🎯 Phase 7B — Critical Enhancements (Weeks 11-13, 38h)

**⭐ Mar 13: Interview-ready milestone.**

### 7B.1 — Testcontainers Integration Tests (~20h)
- Setup for MySQL + Kafka (2h)
- identity: auth + JWT integration tests (3h)
- product: controller + category filter tests (3h)
- order: full order placement flow (4h)
- notification: Kafka consumer with real broker (3h)
- chat: WebSocket connection + broadcast (3h)
- Shared test base + utilities (2h)

### 7B.2 — Redis Caching (~5h)
- Redis dep + RedisTemplate config (1h)
- Spring Cache abstraction (1h)
- product-service: @Cacheable + @CacheEvict (2h)
- Cache metrics (1h)

### 7B.3 — Resilience4j Circuit Breaker (~3h)
- Dep + config (0.5h)
- order→product circuit breaker (1h)
- Retry + fallback (1h)
- Metrics (0.5h)

### 7B.4 — Metrics Enrichment (~5h)
- Add counters: refresh.rotate.*, rate.limit.hit{endpoint}, outbox.publish.*, jwks.key.served (2h)
- Tag enrichment: role, endpoint, reason (1h)
- @Timed on critical methods (1h)
- Grafana dashboard JSON (1h)

### 7B.5 — Theory Consolidation (~5h)
- Transaction propagation deep (self-invocation trap) (1h)
- AOP mechanics (JDK proxy vs CGLIB) (1h)
- Saga pattern articulation (1h)
- CAP theorem (0.5h)
- Eventual consistency patterns (0.5h)
- Written interview talking points (1h)

---

## 🔧 Phase 7C — Real-world SDE2 Skills (Weeks 14-15, 21h)

### 7C.1 — CI/CD Pipeline (~4h)
- GitHub Actions for identity + product (2h)
- PR workflow: build + test + lint (0.5h)
- Main merge: Docker image build (0.5h)
- Secret management + status badges (0.5h)
- Rollback procedure doc (0.5h)

### 7C.2 — Distributed Tracing (~6h)
- OpenTelemetry starter across services (1h)
- Jaeger in docker-compose (1h)
- Trace propagation verified in Jaeger UI (2h)
- Custom spans on business ops (1h)
- Correlate with MDC log correlation ID (1h)

### 7C.3 — Zero-downtime Migration (~2h)
- 3-step pattern demo (nullable → backfill → NOT NULL)
- Documentation + runbook

### 7C.4 — ADRs + Runbooks (~3h)
- ADR template (0.5h)
- 3 ADRs (outbox vs event sourcing / manual JWKS / Caffeine vs Redis) (1h)
- Incident runbook template + 1 example (1h)
- Post-mortem template (0.5h)

### 7C.5 — Load Testing (~3h)
- k6 setup (1h)
- Order placement at 50/100/200 RPS (1h)
- p50/p95/p99 measurement + cache comparison (1h)

### 7C.6 — Feature Flags (~2h)
- Config-driven toggle (0.5h)
- Example flag + gradual rollout pattern (0.5h)
- Kill switch pattern (0.5h)
- Documentation (0.5h)

### 7C.7 — Dependency Security Scan (~1h)
- OWASP dep-check Maven plugin (0.5h)
- CVE interpretation docs (0.5h)

---

## ☁️ Phase 7D — Cloud-native (Weeks 16-18, 43h)

### 7D.1 — Spring Cloud Gateway (~18h)
- Gateway scaffolding (2h)
- Routes for all 5 services (2h)
- Global filters: CorrelationId + JWT pre-validation (4h)
- Rate limiting at gateway (Redis-backed) (3h)
- CORS (1h)
- Circuit breaker at gateway (2h)
- Request/response logging (2h)
- Integration tests + revision note (2h)

### 7D.2 — Kubernetes (~25h)
- Minikube setup (1h)
- Deployment manifests per service (3h)
- Service manifests (ClusterIP + LoadBalancer for Gateway) (2h)
- ConfigMaps for non-sensitive config (2h)
- Secrets for DB/JWT keys (2h)
- Ingress controller + rules (3h)
- Liveness + readiness probes (2h)
- HPA (2h)
- Resource limits + requests (2h)
- Namespace isolation (1h)
- kubectl workflow + port-forward debug (2h)
- End-to-end deployment test (3h)

---

## 🤖 Phase 7E — AI Agent (Week 19, 15h)

### 7E.1 — Spring AI setup (~3h)
- spring-ai-anthropic-starter dep (0.5h)
- API key config (0.5h)
- Hello world ChatClient (1h)
- Error handling (1h)

### 7E.2 — Tool calling (~6h)
`agent-service` with 3 tools:
- @Tool getOrderStatus(orderId) → calls order-service (2h)
- @Tool initiateRefund(orderId, idempotencyKey) → payment flow (2h)
- @Tool checkProductStock(productId) → calls product-service (2h)

### 7E.3 — RAG with pgvector (~4h)
- pgvector extension + Postgres container (1h)
- return-policy.md + faq.md ingestion (0.5h)
- VectorStore config + document pipeline (1h)
- QuestionAnswerAdvisor integration (1h)
- "What's your refund policy?" test (0.5h)

### 7E.4 — Observability + guardrails (~2h)
- Log (user message, tool call, result) tuples (0.5h)
- Micrometer counters + token tracking (0.5h)
- Max iterations guard (0.5h)
- Cost tracking + per-user quota demo (0.5h)

---

## 📖 Phase 7F — Interview Prep (Week 20 + ongoing, 30h)

### 7F.1 — STAR Stories (~5h)
From this project:
- Production debug (CorrelationId story)
- Decision making (ADR story)
- Trade-off (outbox vs event sourcing)
- Performance (Redis cache impact)

### 7F.2 — Mock Interviews (~15h)
- 3 DSA mocks (6h)
- 3 system design mocks (6h)
- 2 behavioral mocks (3h)

### 7F.3 — Resume + Applications (~5h)
- Resume with project metrics (2h)
- LinkedIn update (1h)
- Target companies + tracker (1h)
- First 20-30 applications (1h)

### 7F.4 — Portfolio README + Diagram (~5h)
- Top-level README + architecture diagram (3h)
- Per-service README (1h)
- Video walkthrough optional (1h)

---

## 🔖 Pending verifications (KIV — Keep In View)

Items implemented but **end-to-end verification deferred** to natural integration moments.

| Item | Implemented in | Verify in |
|---|---|---|
| product-service full JWT flow (Tests 1-3 with real identity JWT) | MT-P1 | order-service build (Week 4-5) — natural cross-service call |
| CorrelationId propagation across services | MT-P2 | order-service build (Week 4-5) — RestClient outbound interceptor |
| MDC + logback pattern output in logs | MT-P2 | Any curl during Week 1-10 — just visual check in terminal |
| Correlation ID in error JSON body | MT-P2 | Any 401/403 response during Week 1-10 |
| Actuator endpoints (dev full, prod minimal) | MT-P1 (partial) | Phase 7B metrics enrichment (Week 12) |

**Rule:** Don't explicitly schedule verification unless something seems broken. Rely on natural integration moments. If anything unexpected, handle as hotfix.

---

## 🚨 Risk mitigation

| Risk | Mitigation |
|---|---|
| Phase 7A overrun >15% | Trim 7D K8s scope (minikube only, skip HPA/Ingress depth) |
| Phase 7B overrun | Cut 7C's non-critical (feature flags, dep scan, load test) |
| 1-2 weeks lost to life | 7C is cushion — drop lowest-priority items first |
| Interview process longer than expected | 7E/7F overlap with interview period — natural buffer |

**Lowest-priority items to cut if needed (in order):**
1. Dependency security scan (1h)
2. Feature flags (2h)
3. Load testing (3h)
4. Spring Cloud Gateway (18h — K8s Ingress covers 70%)
5. AI Agent RAG portion (4h — keep tool calling core)

---

## 🚫 Explicitly out of scope (post-April or on-demand)

- Spring Cloud Config Server + Eureka (K8s ConfigMaps + DNS replaces)
- GraphQL (Spring for GraphQL)
- gRPC inter-service
- Kafka Streams (exactly-once, state stores)
- Elasticsearch
- Spring Batch
- Reactive WebFlux + R2DBC
- Multi-tenancy
- Service mesh (Istio/Linkerd)
- A/B testing framework
- Advanced monitoring (SLOs/SLIs, error budgets)
- Chaos engineering

---

## 📝 Decision log

| Date | Decision | Rationale |
|---|---|---|
| 2026-12-04 | Lock 5-service shape | Depth over breadth for SDE2 |
| 2026-12-11 | Option 3 full scope | Interview-ready + bonus coverage |
| 2026-12-12 | Instruct-only mode for product-service | User writes code, I guide |
| 2026-12-13 | Add Spring Data JPA Advanced (MT-P3) | 60% interview topic not in original plan |
| 2026-12-13 | Add real-world SDE2 skills (Phase 7C) | Shift from "interview portfolio" to "SDE2 day-to-day work" |
| 2026-12-13 | Drop Spring Cloud Config/Eureka | K8s ConfigMaps + Gateway covers same signal |
| 2026-12-13 | Add AI Agent (Phase 7E, 15h basic) | 2026-2027 hiring cycle demand |
| **2026-12-13** | **JWKS 3-pass progression (rebuild in order-service, shared library in notification-service)** | **Spaced repetition for deep learning; natural DRY refactor motivation** |

---

## 🎯 Success criteria (by April 30, 2027)

- ✅ 5 microservices running in docker-compose + Kubernetes
- ✅ Shared security library `commerce-security-common` used by 3+ services
- ✅ 60%+ test coverage on critical flows via Testcontainers
- ✅ CI/CD pipeline with automated deployment
- ✅ Distributed tracing visible in Jaeger
- ✅ Grafana dashboards showing metrics
- ✅ AI Agent demo working with real business tools
- ✅ 3+ ADRs + 1 runbook + 1 post-mortem template
- ✅ STAR stories for 10+ behavioral questions
- ✅ 30+ applications sent, 5+ interview loops in progress

**Interview answer:**
> *"I built a 5-service microservice platform — identity, product, order, notification, chat — with Kafka event-driven communication, cross-service JWT authentication via a shared JWKS consumer library, full Dockerization, Kubernetes deployment, CI/CD with GitHub Actions, distributed tracing via OpenTelemetry + Jaeger, and an AI-powered support agent using Spring AI. I treated it as if I were running it in production: idempotency on tool retries, zero-downtime schema migrations, feature flags for gradual rollouts, runbooks for incident response, and ADRs documenting non-obvious architectural decisions."*
