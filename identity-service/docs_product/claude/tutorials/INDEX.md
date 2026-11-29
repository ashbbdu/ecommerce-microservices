# Build-Along Tutorials — Product Service

> **Goal:** read these files in order and build the entire product-service **without looking at any existing code**. Each tutorial gives you specs, then progressive hints, then the full code + line-by-line explanation only after you attempt the task yourself.

**Parent portfolio:** `~/Documents/Personal/ecommerce-microservice/` — contains identity-service (built), product-service (this), and future services (inventory, cart, order, payment).

**Prerequisite:** identity-service built and runnable at `http://localhost:8081`. You will NEED its running JWKS endpoint by MT12.

---

## How to use

Each tutorial has the same shape (see [TEMPLATE.md](TEMPLATE.md)):

1. **Context** — where we are in the build.
2. **Why we need this** — the problem being solved.
3. **Core concepts** — theory to grok before coding.
4. **Your task** — the spec.
5. **Progressive hints** — 3 tiers.
6. **Code reveal** — the full code.
7. **Line-by-line explanation.**
8. **Acceptance criteria.**
9. **Verification.**
10. **Interview Q&A.**
11. **Common pitfalls.**
12. **What NOT to memorize.**

**Discipline rule:** attempt the task first. Peek hints only when truly stuck. Peek the code reveal only after writing your own version.

---

## Reading order & progress

### Phase 1 — Foundations

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT1 | [Project scaffolding + pom.xml + main class](MT1_project_setup.md) | ⏳ pending | Buildable, bootable Spring Boot 3.3.5 skeleton on port 8082 |
| MT2 | Config layering (`application.properties` + dev profile) | ⏳ pending | Port 8082 + DB config + Flyway on |
| MT3 | `BaseEntity` via `@MappedSuperclass` | ⏳ pending | DRY id/createdAt/updatedAt |
| MT4 | Flyway V1 migration (`products` table) | ⏳ pending | Table + schema contract |
| MT5 | `common/` layer (exceptions, DTOs, GlobalExceptionHandler) | ⏳ pending | Standardized error envelope |

### Phase 2 — Product domain (unsecured)

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT6 | `ProductEntity` | ⏳ pending | JPA mapping |
| MT7 | `ProductRepository` | ⏳ pending | Derived queries |
| MT8 | DTOs + Jakarta validation | ⏳ pending | Typed input/output |
| MT9 | `ProductService` + `ProductMapper` | ⏳ pending | Business layer |
| MT10 | `ProductController.create` (unsecured) | ⏳ pending | Smoke test with curl |

### Phase 3 — JWT verification (THE microservice moment)

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT11 | `JwtVerificationProperties` | ⏳ pending | Typed config for JWKS URL |
| MT12 | `JwksClient` (fetch + cache at startup) | ⏳ pending | Public key loaded from identity |
| MT13 | `JwtVerifierService` | ⏳ pending | Local JWT verification |
| MT14 | `JwtAuthenticationFilter` (verify-only) | ⏳ pending | Filter populating SecurityContext |
| MT15 | `SecurityConfig` + protect `POST /products` with admin role | ⏳ pending | End-to-end cross-service auth working |

### Phase 4 — Catalog features

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT16 | `GET /products/{id}` + list endpoint | ⏳ pending | Browse APIs |
| MT17 | Pagination + sort whitelist | ⏳ pending | `Pageable` + `PageResponse` |
| MT18 | Search with JPA Specifications | ⏳ pending | Category/name/price filters |
| MT19 | `PUT` + `DELETE` admin endpoints | ⏳ pending | Full CRUD |

### Phase 5 — Caching

| # | Tutorial | Status | Deliverable |
|---|---|---|---|
| MT20 | Spring Data Redis + `@Cacheable` | ⏳ pending | Hot-product cache |
| MT21 | Cache invalidation | ⏳ pending | Correctness on update/delete |

---

## Legend

- ⏳ **pending** — tutorial not yet written.
- ✅ **done** — tutorial written and verified against shipped code.
- 🔒 **blocked** — depends on an unfinished prior MT.

---

## Companion references

- [TEMPLATE.md](TEMPLATE.md) — the structural template every tutorial follows.
- `../MASTER_PLAN.md` — this service's roadmap.
- `../notes/` — short reference notes.
- Identity-service tutorials at `../../identity-service/docs/claude/tutorials/` — reference them where this service reuses patterns.

---

## For future sessions

- Tutorials are written one at a time (or in small batches). Progress tracked in the status table above.
- Order of production: MT1 → MT2 → ... in sequence. Don't jump — each tutorial assumes previous ones are complete.
- When a new MT is shipped, write its tutorial the **same session** while context is fresh.
