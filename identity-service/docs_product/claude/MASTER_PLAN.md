---
name: Product Service — MASTER PLAN
description: Living master document for the Product (Catalog) microservice. Second service in the SDE2 prep e-commerce portfolio. Started 2026-10-31.
type: project
---

# Product Service — Master Plan

**Last updated:** 2026-10-31
**Started:** 2026-10-31 (Week 4 of overall e-commerce roadmap)
**Target completion:** 2026-11-16 (end of Week 4) — Catalog with search & pagination

**Parent roadmap:** `~/Documents/Personal/ecommerce-microservice/identity-service/docs/claude/MASTER_PLAN.md` (Week 4 slot)

---

## 1. What this service does

Product catalog for the e-commerce platform. CRUD on products, search by name/category, pagination with sort-whitelist, Redis caching for hot products (later).

### Scope boundaries
- **Does:** store product metadata, serve search/listing APIs, authenticate incoming requests via JWTs issued by identity-service.
- **Does NOT:** manage inventory (stock levels → inventory-service, Week 6), prices in multiple currencies (future enhancement), reviews/ratings (future service).

### Users
- **Admin:** creates/updates/deletes products via secured endpoints.
- **Any authenticated user:** browses products via GET endpoints.
- **Future:** anonymous read access via API Gateway (Week 5).

---

## 2. Microservice contract with identity-service

- **Auth:** every protected endpoint requires `Authorization: Bearer <jwt>`.
- **JWT verification:** fetch identity's `/.well-known/jwks.json` at startup, cache the RSA public key in-memory, verify incoming JWTs locally. **Zero network calls per request** after startup.
- **No DB sharing:** Catalog has its own `catalog` schema in the shared MySQL instance. Never queries identity's `users` table.
- **No calls back to identity:** stateless verification only.

### Why this architecture
Teaches the real "microservices" moment: service-to-service trust is established via asymmetric cryptography and a published metadata endpoint, not shared secrets or synchronous API calls on the hot path.

---

## 3. Technology stack

- **Spring Boot 3.3.5** (same as identity for consistency; shared library possible later).
- **Java 21** (same reasoning).
- **MySQL 8** (shared instance, separate schema).
- **Flyway** for migrations.
- **jjwt** for JWT verification (same lib as identity, but only `verifyWith(publicKey)` branch exercised).
- **Lombok** + records.
- **Jakarta Validation** for request DTOs.
- **springdoc-openapi** (deferred to Phase 5, cross-service).
- **Redis** (Week 4 later task, for product caching).

---

## 4. Build order (micro-tasks)

### Phase 1 — Foundations
- [x] **MT1** — Project scaffolding: directory tree + `pom.xml` + `CatalogServiceApplication.java` + Maven Wrapper + smoke test. ✅ 2026-11-26 (teach-mode; revision note at `docs_product/claude/revision/MT1_project_scaffolding.md`)
- [x] **MT2** — Config layering: `application.properties` (base) + `application-dev.properties` (DEBUG overrides) + `application-prod.properties` (INFO override placeholder); port 8082; `spring.profiles.active=dev` default. ✅ 2026-11-26 (revision note: `revision/MT2_config_layering.md`)
- [x] **MT3** — `BaseEntity` via `@MappedSuperclass` + `@EntityListeners(AuditingEntityListener.class)` + `@Id`/`@GeneratedValue(IDENTITY)` + `@CreatedDate`/`@LastModifiedDate` (Spring Data path). JPA + MySQL driver added; `@EnableJpaAuditing` on main class (Option A, consistent with identity-service). ✅ 2026-11-26 (revision note: `revision/MT3_base_entity_and_auditing.md`)
- [x] **MT4** — Flyway V1 migration: `products` table (`DECIMAL(10,2)` price, `DATETIME(6)` timestamps, named constraints, `utf8mb4` charset, InnoDB engine). ✅ 2026-11-27 (revision note: `revision/MT4_flyway_v1_migration.md`)
- [x] **MT5** — `common/` layer: `BusinessException` (abstract) + `ResourceNotFoundException` + `ResourceAlreadyExistsException`; `ErrorResponse` (record with factory methods); `PageResponse<T>` (generic wrapper over Spring Page); `GlobalExceptionHandler` with 6 handlers (404/409/400×3/500). Added `spring-boot-starter-validation` dep. ✅ 2026-11-28 (revision note: `revision/MT5_common_layer.md`). Carry-forward: duplicate method name in GEH (nit, fix in MT6-adjacent).

### Phase 2 — Product domain (unsecured first, security in Phase 3)
- [x] **MT6** — `ProductEntity` extending `BaseEntity` (name/description/price/category; `@Table(name="products")`, `@Getter`, `@Builder`, `@AllArgsConstructor(PRIVATE)`, `@NoArgsConstructor(PROTECTED)`; `BigDecimal` for price with `precision=10, scale=2`; `columnDefinition="TEXT"` for description). ✅ 2026-11-28 (revision note: `revision/MT6_product_entity.md`)
- [x] **MT7** — `ProductRepository` interface extending `JpaRepository<ProductEntity, Long>` + `JpaSpecificationExecutor<ProductEntity>` + `existsByName(String)` custom derivation. ✅ 2026-11-28 (revision note: `revision/MT7_product_repository.md`)
- [x] **MT8** — DTOs as records: `CreateProductRequest` (@NotBlank/@NotNull/@Positive/@Size with custom messages) + `ProductResponse` (full outbound shape with id + timestamps, no validation). ✅ 2026-11-28 (revision note: `revision/MT8_dtos_request_response.md`)
- [x] **MT9** — `ProductService` interface + `ProductServiceImpl` (`@Service` + `@RequiredArgsConstructor` + per-method `@Transactional`) + `ProductMapper` (`@Component`, entity↔DTO conversions). `create()` with existsByName dedupe check + ResourceAlreadyExists throw; `getById()` with ResourceNotFound throw. ✅ 2026-11-28 (revision note: `revision/MT9_service_and_mapper.md`)
- [x] **MT10** — `ProductController` with `@RestController` + `@RequestMapping("/api/v1/products")` + `@Validated` (class-level for param validation). `POST /api/v1/products` → `create` with `@Valid @RequestBody` + `ServletUriComponentsBuilder` Location header + 201 Created; bonus `GET /{productId}` ahead of schedule with `@Positive` path param validation (partial MT16). All 6 integration tests green (201/409/400 validation/404/400 type-mismatch/200). ✅ 2026-11-28 (revision note: `revision/MT10_product_controller.md`)

### Phase 3 — Cross-service JWT verification (THE microservice moment)
- [ ] **MT11** — `JwtVerificationProperties` via `@ConfigurationProperties` (JWKS URL, issuer, expected audience).
- [ ] **MT12** — `JwksClient` — fetches JWKS from identity-service at boot, parses into RSAPublicKey, caches with keyId.
- [ ] **MT13** — `JwtVerifierService` — verifies incoming JWTs using cached public key, extracts claims.
- [ ] **MT14** — `JwtAuthenticationFilter` — verification-only (no issuing). Reusable pattern from identity's filter but with identity's public key, not shared secret.
- [ ] **MT15** — `SecurityConfig` + wire filter + protect `POST /products` with `@PreAuthorize("hasRole('ADMIN')")`.

### Phase 4 — Round out Catalog
- [ ] **MT16** — `GET /api/v1/products/{id}` + `GET /api/v1/products` (list, no pagination yet).
- [ ] **MT17** — Pagination with `Pageable` + sort whitelist.
- [ ] **MT18** — Search with JPA `Specifications` (category, name LIKE, price range).
- [ ] **MT19** — Admin endpoints: `PUT`, `DELETE`.

### Phase 5 — Caching (end of Week 4)
- [ ] **MT20** — Spring Data Redis + `@Cacheable` on `getProductById`.
- [ ] **MT21** — Cache invalidation on update/delete.

### Deferred to cross-service work
- Testing (Phases 4 identity-equivalent) → Catch-up Week.
- Observability (correlation IDs, metrics, OpenAPI, Docker) → Catch-up Week, cross-service.
- Rate limiting on `/products` reads — only after we see realistic load patterns at the Gateway.

---

## 5. Design notes locked in before build

1. **JWT verification = JWKS fetch at startup, cache in-memory.** Deferred: lazy fetch on unknown kid for rotation.
2. **DB per service via separate schemas.** Catalog never touches `users` schema.
3. **First endpoint = secured `POST /products`** — forces the auth stack end-to-end from day 1.
4. **Copy-paste of shared code (BaseEntity, common/, filter patterns) from identity.** Shared library extraction = Jan 2027 Spring internals week. For now, duplication wins over premature abstraction.

---

## 6. Current state

- Directory exists (`~/Documents/Personal/ecommerce-microservice/product-service/`).
- Only `.project` file present (Eclipse metadata, harmless).
- Docs scaffolded this session: `docs/claude/MASTER_PLAN.md`, `tutorials/INDEX.md`, `tutorials/TEMPLATE.md`, `tutorials/MT1_project_setup.md`, empty `notes/`.
- **No code yet.** MT1 tutorial walks the user through creating everything from scratch.

---

## 7. Ports + endpoints map

| Service | Port | Base path |
|---|---|---|
| identity-service | 8081 | `/api/v1/auth`, `/api/v1/users`, `/.well-known/jwks.json` |
| **product-service** | **8082** | `/api/v1/products` |
| (future) catalog-service aggregator | — | — |

---

## 8. References

- **Reference project style:** same as identity — mirror `~/Documents/Personal/task-management.zip` idioms. See `../identity-service/docs/claude/REFERENCE_TASK_MANAGEMENT.md`.
- **Identity service MASTER_PLAN:** `~/Documents/Personal/ecommerce-microservice/identity-service/docs/claude/MASTER_PLAN.md` — the authoritative portfolio-wide roadmap.
- **Identity tutorials:** `~/Documents/Personal/ecommerce-microservice/identity-service/docs/claude/tutorials/` — reference them where this service reuses patterns.
- **JWKS endpoint we'll consume:** `http://localhost:8081/.well-known/jwks.json` (identity-service running locally).
