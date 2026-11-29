# ⏸ Deferred Items — Must Not Lose Track

> **Rule:** Nothing in this list gets skipped forever. Each has a scheduled "return" week. Review this file at the start of every new week.

**Last reviewed:** 2026-10-31

---

## 🧪 Phase 4 — Testing (6+ MTs deferred)

### What was done
- ✅ MT19 (partial) — ONE unit test written: `UserServiceImplTest.register_shouldThrow_whenEmailAlreadyExists`

### What's deferred

| MT | Scope | Return when |
|---|---|---|
| **MT19** (rest) | ~5 more unit tests across `UserServiceImpl`, `AuthServiceImpl`, `JwtService` | After Catalog + Gateway, before Inventory |
| **MT20** | `@WebMvcTest` for `AuthController` + `UserController` with MockMvc + jsonPath | Same |
| **MT21** | `@DataJpaTest` for `UserRepository` with Testcontainers MySQL | Same |
| **MT22** | Full E2E test (register → approve → login → `/me` → bad token) | Same |

### Why defer
- Testing feels abstract in isolation. Multiplies in value when applied to multi-service code (regressions catch cross-service breakages).
- Return as a cross-service exercise: write tests for BOTH identity AND Catalog in one block.

### Scheduled return
**After Week 5 (API Gateway done) and before Week 6 (Inventory).** Call it "Catch-up Week" between Weeks 5 and 6.

---

## 📊 Phase 5 — Observability + Operability (5 MTs deferred)

### What's deferred

| MT | Scope | Return when |
|---|---|---|
| **MT23** | `CorrelationIdFilter` + MDC + JSON Logback | Catch-up Week (post-Gateway) — do for BOTH services |
| **MT24** | Micrometer counters + `/actuator/prometheus` | Same — counters for both services, cross-service Grafana later |
| **MT25** | springdoc-openapi + `OpenApiConfig` | Same — individual service docs; aggregated at Gateway |
| **MT26** | `application-prod.properties` + env-var-only secrets | Same |
| **MT27** | Multi-stage Dockerfile + docker-compose with MySQL | **Multi-service compose** — one `docker-compose.yml` for identity + Catalog + MySQL |

### Why defer
- Phase 5 originally scaffolding — payoff only visible in multi-service state.
- Correlation IDs across services (Week 10 Jaeger) make sense only with ≥2 services.
- Metrics across services (Grafana) same.
- Docker compose for 1 service is minimal lesson; for 2+ services it's real learning.

### Scheduled return
**Catch-up Week between Weeks 5 and 6.** Full Phase 5 applied cross-service.

---

## 🚦 MT29 — Rate limiting (deferred to post-Catalog)

| MT | Scope |
|---|---|
| **MT29** | Rate limiting on `/login` + `/register` (Bucket4j token-bucket, per-IP, 429 + Retry-After) |

### Why defer
- User (2026-10-31) prioritized cross-service connectivity (Catalog service, Week 4) over polishing identity further.
- Rate limiting feels academic in single-service state — real win is behind the API Gateway where cross-service limits apply.
- Interview answer still required ("I built token-bucket rate limiting using Bucket4j, per-IP, 429 with Retry-After") — just build it later.

### Scheduled return
**Either** fold into Catch-up Week (Nov 24-30) alongside Phase 4/5 work, **or** as a standalone 1-day block after Gateway. User's call when the time comes.

---

## 📬 MT30 — Outbox Pattern + Kafka Events (deferred to Week 8)

| MT | Scope |
|---|---|
| **MT30** | Publish `UserRegistered` event via outbox pattern (Kafka) |

### Why defer
- Needs Kafka setup, which comes in **Week 8** (Order service — natural event source).
- Half-building without Kafka = half the lesson.

### Scheduled return
**Week 8 (Dec 8-14).** After Kafka setup for Order service, add outbox to identity service for `UserRegistered` event using the SAME Kafka infrastructure.

---

## 📌 Catch-up Week — the big return block

**Timing:** Between Week 5 (API Gateway complete) and Week 6 (Inventory).

**Scope:**
1. Phase 4 testing for BOTH identity + Catalog (unit + slice + E2E).
2. Phase 5 observability for BOTH:
   - Correlation ID propagation across services via Gateway.
   - JSON logs with correlation ID in both services.
   - Micrometer counters in both.
   - OpenAPI individual + aggregated via Gateway.
3. **One** `docker-compose.yml` for identity + Catalog + Gateway + MySQL.
4. Prod profile for both services with env-var-only secrets.

**Expected time:** 1 week focused work.

---

## 📅 Updated schedule (with deferrals factored in)

| Week | Dates | Focus |
|---|---|---|
| Current (end Oct) | Phase 6 — MT31, MT28, MT29 |
| Week 4 (Nov 10-16) | Catalog service |
| Week 5 (Nov 17-23) | API Gateway |
| **Catch-up (Nov 24-30)** | **🔥 Return to Phase 4 + Phase 5, cross-service** |
| Week 6 (Dec 1-7) | Inventory (originally slot for concurrency work) |
| Week 7 (Dec 8-14) | Cart |
| Week 8 (Dec 15-21) | Order Part 1 + MT30 (outbox + Kafka) |
| Week 9 (Dec 22-28) | Order Part 2 + Payment |
| Week 10 (Dec 29-Jan 4) | System integration + full observability stack |

Note: original plan had Inventory as Week 6; adding catch-up pushes everything by one week. **Still finishes before 2026-12-31 target.**

If falls behind: catch-up week can compress to 3-4 days, or we skip MT25 (OpenAPI) and MT26 (prod profile) until final polish.

---

## Review protocol

- **Start of each week:** scan this file.
- **End of each week:** update items from here if resolved.
- **Catch-up Week:** this file drives the entire week's work.
- **No deferred item is "forgotten"** — if we never return, it's a bug in planning.
