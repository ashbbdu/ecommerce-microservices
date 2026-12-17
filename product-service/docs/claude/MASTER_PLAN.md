---
name: Product Service — Phase 7A MASTER PLAN
description: Product-service microservice integration build. JWKS consumer + role-based access + cross-service auth. Teach-mode full depth.
type: project
---

# Product Service — Phase 7A MASTER PLAN

**Started:** 2026-12-11
**Target completion:** Week 1-2 of 19-week Phase 7 plan (~22h total)
**Teach mode:** Full depth (catalog rebuild pattern — write code + teach every file + explain WHY per step)
**Base package:** `com.commerce.catalog` (DO NOT rename to `com.ashish.ecommerce.*`)
**Reference service:** `../identity-service-v2/` — source of pattern for SecurityConfig / JwtAuthenticationFilter / filters / error handlers

---

## Context (pre-Phase 7A)

Product-service already has catalog work from Phases 1-10 (catalog rebuild track):

**Existing files (verified 2026-12-11):**
- `CatalogServiceApplication.java` — main class, Spring Boot 3.3.5
- `product/ProductEntity.java`, `ProductRepository.java`, `ProductService.java` (interface), `ProductServiceImpl.java`, `ProductMapper.java`, `ProductController.java`
- `product/dto/request/CreateProductRequest.java`, `dto/response/ProductResponse.java`
- `common/BaseEntity.java`, `common/advice/GlobalExceptionHandler.java`
- `common/exception/`: BusinessException, ResourceNotFoundException, ResourceAlreadyExistsException
- `common/dto/response/`: ErrorResponse, PageResponse

**Existing deps (pom.xml):** web, validation, flyway (core+mysql), data-jpa, mysql-connector, lombok, test. NO Spring Security, NO jjwt yet.

**Gaps (Phase 7A closes these):**
- No authentication / authorization
- No JWT verification against identity's JWKS
- No `@PreAuthorize` role guards on product CRUD
- No CorrelationIdFilter / MDC (observability)
- No SecurityErrorResponseWriter (401/403 error shape consistency)

---

## MT breakdown

### MT-P1 — Spring Security baseline + JWKS consumer (~8h) ⭐ foundation
- Add deps: `spring-boot-starter-security`, `jjwt-api/impl/jackson`, `caffeine` (JWKS cache)
- `security/SecurityConfig` — SecurityFilterChain stateless, CSRF off, basic permitAll setup
- `jwks/JwkProperties` — `@ConfigurationProperties(prefix="identity.jwks")` with URL + cache TTL
- `jwks/JwkProvider` — RestClient fetch `/.well-known/jwks.json`, parse `n` + `e`, build `RSAPublicKey` via KeyFactory + RSAPublicKeySpec, Caffeine cache (TTL from config)
- `security/jwt/JwtService` — verification-only (no signing); `parseAndVerify(token)` returns Claims; uses JwkProvider.getPublicKey(kid)
- `security/jwt/JwtAuthenticationFilter` skeleton (OncePerRequestFilter, extends similar to identity's pattern)
- Smoke test: generate JWT via identity → send to product `/api/v1/products/me-check` → 200 OK

### MT-P2 — JwtAuthenticationFilter full logic (~4h)
- 11-branch flow adapted for validation (reuse identity's MT16a-k branches minus issuance)
- `CustomUserDetails` adapter OR direct Claims-based Principal (decide during teach — product doesn't have UserEntity, probably direct Claims Principal)
- `SecurityErrorResponseWriter` — JSON error write matching identity's shape
- `CustomAuthenticationEntryPoint` + `CustomAccessDeniedHandler`
- Wire into SecurityFilterChain via addFilterBefore + exceptionHandling DSL

### MT-P3 — Role-based access + @PreAuthorize (~3h)
- `@EnableMethodSecurity` on SecurityConfig
- ProductController guards:
  - `GET /api/v1/products` → authenticated (USER or ADMIN)
  - `GET /api/v1/products/{id}` → authenticated
  - `POST /api/v1/products` → `@PreAuthorize("hasRole('ADMIN')")`
  - `PUT /api/v1/products/{id}` → ADMIN
  - `DELETE /api/v1/products/{id}` → ADMIN
- `GlobalExceptionHandler.handleAccessDenied` for `AuthorizationDeniedException` (dual-authz pattern from identity MT17)

### MT-P4 — CorrelationIdFilter + MDC + logback (~2h)
- `common/filter/CorrelationIdFilter` — reuse identity MT23 pattern
- `logback-spring.xml` — dev text + prod JSON (profile-aware)
- ErrorResponse enriched with correlationId from MDC

### MT-P5 — Finish product CRUD polish (~3h)
- Review existing endpoints, add any missing: pagination, filter by category, search
- Pagination via Spring Data `Pageable` + wrap in `PageResponse<ProductResponse>`
- ProductMapper polish

### MT-P6 — Integration smoke test + Swagger (~2h)
- Full flow: identity login → get JWT → call product endpoints with Bearer → verify each role path
- springdoc-openapi-starter-webmvc-ui + OpenApiConfig (Bearer security scheme)
- Document curl smoke-test script in revision note

---

## Total: ~28h over Weeks 1-2.5 (updated 2026-12-13)

| MT | Scope | Hours | Status |
|---|---|---|---|
| MT-P1 | Spring Security + JWKS consumer + JwtAuthenticationFilter + role-based @PreAuthorize + Custom EntryPoint/AccessDeniedHandler + AuthorizationDeniedException handler (originally planned as MT-P1 + P2 + P3 — consolidated during execution) | 10h | ✅ CLOSED 2026-12-13 |
| MT-P2 | CorrelationIdFilter + MDC + logback (reuse identity MT23 pattern) | 2h | ✅ CLOSED 2026-12-13 |
| **MT-P3** | **Spring Data JPA Advanced** (NEW — added 2026-12-13) | **10h** | ✅ CLOSED 2026-12-15 (Sub-step 7 Locking deferred to Phase 7B) |
| MT-P4 | Product CRUD polish — integrated with MT-P3 (list, update, delete endpoints with pagination/filter) | 2h | ✅ (merged into MT-P3 Sub-steps 2+4) |
| MT-P5 | Integration smoke test + Swagger (springdoc-openapi + OpenApiConfig) | 2h | ✅ CLOSED 2026-12-15 |
| MT-P5 | Integration smoke test with identity + Swagger (springdoc-openapi + OpenApiConfig) | 2h | ⏳ |
| MT-P6 | Dockerfile + add to compose (deferred — covered in MT27 Phase 7A tail) | — | Deferred |
| **Total** | | **~26h** | |

---

## MT-P3 — Spring Data JPA Advanced (NEW — detailed breakdown)

### Why added 2026-12-13
User-requested. ~60% of SDE2 interviews ask JPA depth. Topics NOT naturally covered by project without dedicated MT.

### Prerequisite — add `Category` entity + relationship

Product currently has no relationships. For N+1 / `@EntityGraph` / Specifications to be meaningful, add:
- `CategoryEntity` (one-to-many → `ProductEntity`)
- `@ManyToOne` on Product → Category (LAZY)
- Flyway V2 migration: `categories` table + `products.category_id` FK

### Sub-steps (6 concepts)

| Step | Topic | Hours |
|---|---|---|
| 3.1 | Add Category entity + ManyToOne relationship (Flyway V2 migration) | 1.5h |
| 3.2 | Pagination + Sorting (`Pageable`, `Page<T>`, `Sort`, `PageResponse` wrapper) on list endpoint | 1.5h |
| 3.3 | `@Query` — JPQL + native query examples on ProductRepository | 1.5h |
| 3.4 | Specifications — dynamic filter: `GET /products?category=X&minPrice=Y&maxPrice=Z` | 2h |
| 3.5 | Projections — interface-based (list summary) + DTO-based (@QueryProjection) | 1h |
| 3.6 | N+1 demo → fix via `@EntityGraph` on fetchAllWithCategory() | 1.5h |
| 3.7 | Optimistic locking — `@Version` on Product; concurrent price update demo | 0.5h |
| 3.8 | Pessimistic locking — `@Lock(LockModeType.PESSIMISTIC_WRITE)` on stock decrement (conceptual/demo) | 0.5h |
| **Total** | | **10h** |

### Interview concepts covered
- Static vs dynamic queries (Query methods vs Specifications vs @Query)
- JPQL vs native SQL trade-offs
- `Page<T>` vs `Slice<T>` vs `List<T>` return types
- Fetch strategies (LAZY default + N+1 problem + @EntityGraph override per-query)
- Projection types: entity vs interface (closed/open) vs DTO
- Concurrency control: @Version (optimistic) vs SELECT FOR UPDATE (pessimistic) + use cases
- LockModeType options (OPTIMISTIC, PESSIMISTIC_READ, PESSIMISTIC_WRITE, PESSIMISTIC_FORCE_INCREMENT)

### Deliverables
- 1 new entity (Category)
- 1 Flyway migration (V2)
- 4-5 new repository query methods
- Enriched ProductController (list with filter, update with optimistic lock)
- Revision note `MT-P3_jpa_advanced.md` with interview talking points

---

## Package layout (new in Phase 7A)

```
com.commerce.catalog
├── product/                 (existing - catalog rebuild)
├── common/                  (existing - catalog rebuild)
├── security/                (NEW - MT-P1)
│   ├── SecurityConfig.java
│   ├── SecurityErrorResponseWriter.java
│   ├── CustomAuthenticationEntryPoint.java
│   ├── CustomAccessDeniedHandler.java
│   └── jwt/
│       ├── JwtService.java
│       └── JwtAuthenticationFilter.java
├── jwks/                    (NEW - MT-P1)
│   ├── JwkProperties.java
│   └── JwkProvider.java
└── config/                  (NEW if needed - MT-P1)
```

---

## Decisions locked

- **Package:** `com.commerce.catalog.*` (NOT `com.ashish.ecommerce.product.*`)
- **JWKS impl:** manual parsing via `RestClient` + `KeyFactory` + Caffeine cache. NO Nimbus JOSE+JWT.
- **Teach depth:** full catalog-rebuild style — I write code, teach each file, explain WHY per step
- **MT naming:** `MT-P{N}` prefix (P = product) to distinguish from identity's MT1-31
- **Revision filename:** `MT-P{N}_slug.md`
- **Identity JWKS URL:** `http://localhost:8081/.well-known/jwks.json` (dev); env-var in prod

---

## Session log

### 2026-12-11 — Phase 7A kicked off
- User locked Option 3 full-scope plan
- Confirmed: teach mode + keep package + manual JWKS
- Docs structure created (MASTER_PLAN, CODEBASE_GUIDE, revision/)
- Next: MT-P1 (Spring Security baseline + JWKS consumer)

---

## Reference

- **identity-service-v2:** `../../../identity-service-v2/` — primary pattern source. Mirror SecurityConfig, filter chain, error writer, filter ordering.
- **identity-service-v2 MASTER_PLAN:** `../../../identity-service-v2/docs/claude/MASTER_PLAN.md`
- **identity-service-v2 CODEBASE_GUIDE:** `../../../identity-service-v2/docs/claude/CODEBASE_GUIDE.md`
- **MT31 RS256+JWKS revision:** `../../../identity-service-v2/docs/claude/revision/MT31_rs256_jwks.md` — explains the JWKS producer side
