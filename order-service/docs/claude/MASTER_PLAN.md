---
name: Order Service — MASTER PLAN
description: Order service build plan. 11 MTs over ~35h. JWKS rebuild (2nd pass), cascade teach, batch loading, slice+cursor pagination, outbox events.
type: project
---

# Order Service — MASTER PLAN

**Started:** 2026-12-18
**Target completion:** ~Jan 2 2027 (Week 5 end of Phase 7A plan)
**Teach mode:** Mixed — solo for known patterns, guided for NEW concepts (cascade, batch loading, slice/cursor)
**Base package:** `com.commerce.order`
**Port:** 8083
**DB:** `orders` (MySQL)
**Reference service:** `../product-service/` — mirror security/JPA patterns

---

## Context — what's done

- **product-service:** ✅ CLOSED (MT-P1 through MT-P5)
- **identity-service-v2:** ✅ CLOSED (MT1-31)
- **Order-service goal:** Cross-service HTTP consumer of product-service, publishes OrderPlaced events via outbox pattern, rebuilds JWKS consumer from scratch (2nd pass)

---

## MT breakdown (~35h over Weeks 4-5)

| MT | Scope | Mode | Hours | Status |
|---|---|---|---|---|
| MT-O1 | Scaffolding (pom, Flyway V1, BaseEntity, docs) | 🧑 Solo | 2h | ✅ 2026-12-18 |
| MT-O2 | 🔁 Security stack rebuild (JWKS 2nd pass teach) | 👨‍🏫 Guided | 5h | 🚧 next |
| MT-O3 | Order + OrderItem entities + state machine | Mixed | 4h | ⏳ |
| MT-O4 | 🎓 Cascade deep teach — CascadeType.ALL + orphanRemoval | 👨‍🏫 Guided | 1h | ⏳ |
| MT-O5 | Repository + Service + Mapper | 🧑 Solo | 3h | ⏳ |
| MT-O6 | POST /orders with product-service HTTP client | Mixed | 4h | ⏳ |
| MT-O7 | GET /orders endpoints + ownership check | 🧑 Solo | 3h | ⏳ |
| MT-O8 | 🎓 Batch-loading N+1 fix (manual IN-clause) | 👨‍🏫 Guided | 1h | ⏳ |
| MT-O9 | 🎓 Slice + Cursor pagination | 👨‍🏫 Guided | 1h | ⏳ |
| MT-O10 | Outbox event publish (OrderPlaced) | Mixed | 3h | ⏳ |
| MT-O11 | Integration test + Swagger + revision close | Mixed | 2h | ⏳ |

---

## Package layout (will emerge across MTs)

```
com.commerce.order
├── OrderServiceApplication.java
├── common/
│   ├── BaseEntity.java              ✅ MT-O1
│   ├── exception/
│   ├── advice/
│   ├── dto/response/
│   └── filter/
├── security/                         ⏳ MT-O2 (rebuild 2nd pass)
│   ├── SecurityConfig.java
│   ├── SecurityErrorResponseWriter.java
│   ├── CustomAuthenticationEntryPoint.java
│   ├── CustomAccessDeniedHandler.java
│   └── jwt/
│       ├── JwtService.java
│       └── JwtAuthenticationFilter.java
├── jwks/                             ⏳ MT-O2
│   ├── JwksProperties.java
│   ├── JwkProvider.java
│   ├── Jwk.java
│   ├── JwkSet.java
│   └── JwksException.java
├── config/
│   └── OpenApiConfig.java            ⏳ MT-O11
├── order/                            ⏳ MT-O3
│   ├── OrderEntity.java
│   ├── OrderItemEntity.java
│   ├── OrderStatus.java (enum)
│   ├── OrderRepository.java
│   ├── OrderItemRepository.java
│   ├── OrderService.java + Impl
│   ├── OrderMapper.java
│   ├── OrderController.java
│   └── dto/request/response/
├── client/                           ⏳ MT-O6
│   └── ProductServiceClient.java     (RestClient to product-service)
└── outbox/                           ⏳ MT-O10
    ├── OutboxEventEntity.java
    └── OutboxRelayScheduler.java
```

---

## Decisions locked

- **Package:** `com.commerce.order.*` (not `com.commerce.catalog.order.*`)
- **JWKS approach:** Rebuild from scratch (2nd pass teach — spaced repetition per user preference)
- **User reference in orders:** `user_email` only for MT-O1 (snapshot pattern, no identity changes needed)
- **Cascade:** `CascadeType.ALL + orphanRemoval = true` on Order → OrderItems (genuine aggregate)
- **Pagination:** Primary via `Page<T>`; dedicated Slice + Cursor demos in MT-O9
- **N+1 fix for OneToMany:** Batch loading (manual IN-clause pattern from user's project-task reference)
- **Interview-ready milestone check:** By order-service end, user should articulate cross-service auth, aggregate patterns, pagination variants

---

## Session log

### 2026-12-18 — MT-O1 kickoff + closed
- Scaffolding via Spring Initializr-equivalent manual setup
- Flyway V1 creates orders + order_items tables with CASCADE FK
- BaseEntity with IDENTITY strategy
- Env var hybrid: password strict (no default), URL/username defaults
- Debug session: original pom.xml of product-service accidentally overwritten → restored via git
- Scaffolding reference section added to identity-v2 MT1 revision note

---

## Reference

- **product-service MASTER_PLAN:** `../../../product-service/docs/claude/MASTER_PLAN.md`
- **product-service CODEBASE_GUIDE:** `../../../product-service/docs/claude/CODEBASE_GUIDE.md`
- **product-service revision notes:** `../../../product-service/docs/claude/revision/`
- **SDE2 Roadmap:** `../../../SDE2_ROADMAP.md`
- **Scaffolding guide:** `../../../identity-service-v2/docs/claude/revision/MT1_project_scaffolding.md` (scaffolding reference section)
