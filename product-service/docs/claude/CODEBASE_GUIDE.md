# Product Service — Codebase Guide

> **Living document.** Updated after every MT (and major mid-MT steps). Each new file/concept introduced gets a section below. TOC + tree must stay in sync.

**Base package:** `com.commerce.catalog`
**Spring Boot:** 3.3.5 · **Java:** 21
**Last updated:** 2026-12-15 (product-service ✅ COMPLETE — MT-P1 + MT-P2 + MT-P3 + MT-P5 all closed. Next service: order-service)

---

## Table of Contents

1. [Pre-Phase 7A state (catalog rebuild deliverables)](#1-pre-phase-7a-state)
2. [MT-P1 Steps 1-3 — Security deps + config binding (WIP)](#2-mt-p1-steps-1-3--security-deps--config-binding-wip)

---

## Current tree (2026-12-12)

```
product-service/
├── pom.xml                                     # + spring-security + jjwt + caffeine (MT-P1 Step 1)
├── mvnw / mvnw.cmd
├── .env                                        # Local env vars (gitignored)
├── .env.example                                # Template committed to git
├── docs/claude/
│   ├── MASTER_PLAN.md                          # Phase 7A build plan
│   ├── CODEBASE_GUIDE.md                       # THIS file
│   └── revision/
│       ├── INDEX.md
│       └── MT-P1_config_binding_notes.md       # WIP learning notes (Spring Boot gotchas)
└── src/
    ├── main/
    │   ├── java/com/commerce/catalog/
    │   │   ├── CatalogServiceApplication.java  # + @EnableConfigurationProperties(JwksProperties) [MT-P1 Step 3]
    │   │   ├── jwks/                           # NEW package (MT-P1 Step 3)
    │   │   │   ├── JwksProperties.java         # Config record (MT-P1 Step 3)
    │   │   │   ├── Jwk.java                    # Single JWK DTO (MT-P1 Step 4)
    │   │   │   ├── JwkSet.java                 # JWKS wrapper DTO (MT-P1 Step 4)
    │   │   │   ├── JwksException.java          # Custom runtime exception (MT-P1 Step 4)
    │   │   │   └── JwkProvider.java            # JWKS consumer — fetch + parse + cache (MT-P1 Step 4)
    │   │   ├── common/                         # (existing) + MT-P2 additions
    │   │   │   ├── filter/                     # NEW package (MT-P2)
    │   │   │   │   └── CorrelationIdFilter.java  # Request-scoped correlation ID (MT-P2)
    │   │   │   ├── advice/
    │   │   │   │   └── GlobalExceptionHandler.java  # (existing) + AuthorizationDeniedException handler (MT-P1)
    │   │   │   ├── dto/response/
    │   │   │   │   ├── ErrorResponse.java      # (existing) + correlationId field (MT-P2)
    │   │   │   │   └── PageResponse.java       # (existing)
    │   │   │   └── exception/                  # (existing)
    │   │   ├── security/                       # NEW package (MT-P1 Step 5)
    │   │   │   ├── SecurityConfig.java         # Spring Security chain config (MT-P1 Step 6/7)
    │   │   │   ├── SecurityErrorResponseWriter.java  # 401/403 JSON writer (MT-P1 Step 6)
    │   │   │   ├── CustomAuthenticationEntryPoint.java  # 401 handler for no-auth case (MT-P1 Step 7)
    │   │   │   ├── CustomAccessDeniedHandler.java  # 403 handler for URL-level denials (MT-P1 Step 7)
    │   │   │   └── jwt/
    │   │   │       ├── JwtService.java         # JWT parse + verify service (MT-P1 Step 5)
    │   │   │       └── JwtAuthenticationFilter.java  # Per-request JWT auth filter (MT-P1 Step 6)
    │   │   ├── product/
    │   │   │   ├── ProductEntity.java
    │   │   │   ├── ProductRepository.java
    │   │   │   ├── ProductService.java              (interface)
    │   │   │   ├── ProductServiceImpl.java
    │   │   │   ├── ProductMapper.java
    │   │   │   ├── ProductController.java
    │   │   │   └── dto/
    │   │   │       ├── request/CreateProductRequest.java
    │   │   │       └── response/ProductResponse.java
    │   │   └── common/
    │   │       ├── BaseEntity.java
    │   │       ├── advice/GlobalExceptionHandler.java
    │   │       ├── exception/
    │   │       │   ├── BusinessException.java
    │   │       │   ├── ResourceNotFoundException.java
    │   │       │   └── ResourceAlreadyExistsException.java
    │   │       └── dto/response/
    │   │           ├── ErrorResponse.java
    │   │           └── PageResponse.java
    │   └── resources/
    │       ├── application.properties          # base profile config
    │       ├── application-dev.properties      # + identity.jwks.* block [MT-P1 Step 2]
    │       ├── application-prod.properties     # + identity.jwks.* block [MT-P1 Step 2]
    │       └── db/migration/                   # Flyway migrations
    └── test/java/com/commerce/catalog/
```

---

## 1. Pre-Phase 7A state

### Purpose of this section
Document what was already built before Phase 7A security work began. This is the **starting line** for microservice integration.

### CatalogServiceApplication.java (pre-MT-P1)
**Role:** Spring Boot main class (`@SpringBootApplication` + `@EnableJpaAuditing`).
**MT-P1 Step 3 change:** `@EnableConfigurationProperties(JwksProperties.class)` added.

### product/ package (catalog rebuild MT1-10)
Product CRUD skeleton — entity, repo, service, mapper, controller, DTOs. No security yet.

### common/ package
Shared infrastructure — BaseEntity with audit timestamps, exception hierarchy, global exception handler with ErrorResponse + PageResponse records.

---

## 2. MT-P1 Steps 1-3 — Security deps + config binding (WIP)

**Status:** Steps 1-3 complete 2026-12-12. Step 4 (JwkProvider) in progress.

### 2.1 pom.xml changes (MT-P1 Step 1)

**New property:**
- `<jjwt.version>0.13.0</jjwt.version>` — same version as identity-service-v2 for signing/verification consistency

**New dependencies added (5):**

| Dependency | Scope | Why |
|---|---|---|
| `spring-boot-starter-security` | compile | Framework foundation — SecurityFilterChain, @PreAuthorize, SecurityContextHolder |
| `jjwt-api` | compile | JWT parse/verify API — interfaces only (`Jwts`, `Claims`, `JwtParser`) |
| `jjwt-impl` | runtime | JWT library implementation — classpath only, no code reference |
| `jjwt-jackson` | runtime | JSON (de)serialization for jjwt using Jackson |
| `caffeine 3.3.1` | compile | In-memory cache for JWKS public keys with TTL |

**Side effect warning:** Adding `spring-boot-starter-security` triggers Spring Security auto-config → all endpoints become 401 by default with generated password logged at startup. SecurityConfig in Step 6 will fix.

---

### 2.2 application-dev.properties (MT-P1 Step 2)

**New block added:**
```properties
identity.jwks.url=${IDENTITY_JWKS_URL}
identity.jwks.cache-ttl=${IDENTITY_JWKS_CACHE_TTL:PT30M}
identity.jwks.connect-timeout=${IDENTITY_JWKS_CONNECT_TIMEOUT:PT5S}
identity.jwks.read-timeout=${IDENTITY_JWKS_READ_TIMEOUT:PT5S}
identity.jwks.expected-issuer=${IDENTITY_JWKS_EXPECTED_ISSUER}
identity.jwks.max-cache-size=${IDENTITY_JWKS_MAX_CACHE_SIZE:10}
```

**Design:** Hybrid pattern — critical config (url, issuer) fail-fast without defaults; convenience config (timeouts, cache size, TTL) have sensible defaults.

### 2.3 application-prod.properties (MT-P1 Step 2)

Same block but all strict (no defaults). Production = fail-fast on missing env.

### 2.4 .env + .env.example (MT-P1 Step 2)

**`.env`** (gitignored) — local dev env vars:
```bash
export SPRING_PROFILES_ACTIVE=dev
export DB_URL, DB_USERNAME, DB_PASSWORD
export IDENTITY_JWKS_URL, CACHE_TTL, CONNECT_TIMEOUT, READ_TIMEOUT, EXPECTED_ISSUER, MAX_CACHE_SIZE
```

**`.env.example`** (committed) — template with placeholder values for new developers.

**Convention:** Env var names match property names via Spring Boot relaxed binding (e.g., `IDENTITY_JWKS_EXPECTED_ISSUER` → `identity.jwks.expected-issuer`).

---

### 2.5 jwks/JwksProperties.java (MT-P1 Step 3)

**Role:** Type-safe configuration record for all JWKS consumer settings. Immutable, validated at startup, bound from env/properties file.

**Fields (6):**
```java
@Validated
@ConfigurationProperties(prefix = "identity.jwks")
public record JwksProperties(
    @NotBlank @URL String url,
    @NotNull Duration cacheTtl,
    @NotNull Duration connectTimeout,
    @NotNull Duration readTimeout,
    @NotBlank String expectedIssuer,
    @NotNull @Min(1) Integer maxCacheSize
) {}
```

**Why record:** Immutability + concise syntax. Spring Boot 3+ treats records as first-class for `@ConfigurationProperties` with implicit `@ConstructorBinding`.

**Why `@Validated`:** Triggers Jakarta Bean Validation on constructor params. Without this, all annotations silently ignored.

**Why wrapper `Integer`:** Primitive `int` silently defaults to `0` when property missing → zero-size cache = silent bug. Wrapper + `@NotNull` fails fast.

**Why `@URL`:** Hibernate Validator annotation. Catches malformed URLs like `htpp://` at startup, not at first request runtime.

### 2.6 CatalogServiceApplication.java (MT-P1 Step 3)

**Change:** Added `@EnableConfigurationProperties(JwksProperties.class)` on main class.

**Why:** Explicit registration of configuration record as a Spring bean. Centralizes all config bean registrations in one visible location (industry best practice vs `@Component` scatter).

---

### 2.7 jwks/Jwk.java (MT-P1 Step 4)
**Role:** Single JWK (public key) representation per RFC 7517. Jackson deserializes each entry in the `keys` array into this record.
**Fields:** `kty`, `kid`, `use`, `alg`, `n`, `e`. `@JsonIgnoreProperties(ignoreUnknown=true)` for forward compatibility with producer-added fields.

### 2.8 jwks/JwkSet.java (MT-P1 Step 4)
**Role:** Top-level JWKS response wrapper — holds `List<Jwk>`. Multi-key capable (rotation-ready).

### 2.9 jwks/JwksException.java (MT-P1 Step 4)
**Role:** Custom unchecked exception for ALL JWKS-related failures (fetch, parse, kid-not-found, crypto errors). Will be caught and translated to 401 by JwtAuthenticationFilter in Step 6.

### 2.10 jwks/JwkProvider.java (MT-P1 Step 4 — FULL implementation)

**Role:** The JWKS consumer — primary public API `getPublicKey(String kid)` → `PublicKey`. Fully functional:
- Constructor wires RestClient (with connect+read timeouts via `ClientHttpRequestFactorySettings`) + Caffeine cache (TTL + max-size bounded + removal listener)
- `getPublicKey(kid)` — cache-first: `cache.get(kid, this::loadPublicKey)` atomic get-or-create
- `loadPublicKey(kid)` — cache miss path: fetch → find → build
- `fetchJwkSet()` — RestClient call, RestClientException → JwksException wrapping
- `findKeyByKid()` — stream filter + orElseThrow with kid in error message
- `buildRsaPublicKey()` — base64url decode (RFC 4648 §5), BigInteger positive sign (critical), KeyFactory + RSAPublicKeySpec

**Design choices (deep rationale in MT-P1 revision note):**
- `cache.get(key, mappingFunction)` — Caffeine atomic concurrent load (not `getIfPresent` + `put` which has race window)
- `expireAfterWrite` NOT `expireAfterAccess` — guaranteed TTL refresh regardless of hot-key activity
- Custom `JwksException` wrapping all internal errors — abstraction layer (caller doesn't care about RestClientException vs InvalidKeySpecException)
- Constructor-based init (not `@PostConstruct`) — `final` fields + fail-fast startup

**Deferred (post Phase 7A):** JWKS key rotation grace period, Vault/KMS private-key integration, Redis distributed cache for multi-instance product.

**Design decisions:**
- `@Component` + constructor injection (not `@Bean` method or `@PostConstruct`) — fields can be `final`, bean fully initialized before injection, fail-fast at startup
- `RestClient` (Spring 6.1+) over `RestTemplate` (deprecated) or `WebClient` (reactive overkill for sync call)
- `Cache<String, PublicKey>` — key = `kid`, value = generic `PublicKey` interface (future EC key support without API change)
- `expireAfterWrite` (not `expireAfterAccess`) — guaranteed rotation check every TTL, regardless of hot key read traffic
- No network calls in constructor — lazy fetch on first `getPublicKey()` call

**Why decision details in revision/MT-P1_config_binding_notes.md:**
See Section "Constructor vs @PostConstruct vs @Bean method" for full interview talking-points including when to prefer alternative patterns.

**What breaks without it:** Step 5 (JwtService) cannot verify tokens without a `getPublicKey(kid)` source. The skeleton allows parallel work on JwtService to begin referencing the method even before Step 4B/4C implement real logic.

### 2.11 security/jwt/JwtService.java (MT-P1 Step 5)

**Role:** JWT parse + verify service. First real consumer of JwkProvider. Verification-only (no token issuance — that's identity's job).

**Public API:** `parseAndVerify(String token) → Claims`

**Verification chain (delegated to jjwt via fluent builder):**
1. jjwt reads JWT header → calls our `keyLocator` lambda
2. Lambda extracts `kid`, calls `jwkProvider.getPublicKey(kid)` → `PublicKey`
3. jjwt verifies RS256 signature using that public key
4. jjwt checks `iss` claim matches `jwksProperties.expectedIssuer()` (via `.requireIssuer()`)
5. jjwt checks `exp` claim is in future (automatic)
6. Returns `Claims` on success; throws on any failure

**Design choices:**
- `@Service` (not `@Component`) — semantic business-logic bean marker
- `@RequiredArgsConstructor` — Lombok constructor for final fields; Spring injects both deps by type
- `keyLocator` pattern over manual header parsing — jjwt's purpose-built mechanism for asymmetric verification with kid selection
- No try-catch — exceptions bubble to Step 6 filter for 401 translation (ExpiredJwtException, SignatureException, IncorrectClaimException, JwksException all become 401 with specific messages)
- Null/blank token guard early — fail fast before expensive operation
- Debug-level logs — happy path shouldn't spam logs; only visible when troubleshooting

**What breaks without it:** No way to verify JWTs at all. Every product endpoint becomes publicly accessible (no auth). Zero cross-service trust.

**Next:** Step 6 `JwtAuthenticationFilter` will call `jwtService.parseAndVerify(token)` and populate `SecurityContext` from returned `Claims`.

### 2.12 security/SecurityErrorResponseWriter.java (MT-P1 Step 6)
**Role:** Reusable utility for writing 401/403 JSON error responses. Three future consumers: JwtAuthenticationFilter, future AuthenticationEntryPoint, future AccessDeniedHandler. Single source of truth for security error JSON shape.
**Key method:** `write(HttpServletResponse, HttpStatus, message, path) throws IOException`
**Uses:** `ErrorResponse.of()` factory, `ObjectMapper.writeValue()` to response writer.

### 2.13 security/jwt/JwtAuthenticationFilter.java (MT-P1 Step 6)
**Role:** The per-request authentication gate. Extracts Bearer token → verifies via JwtService → builds Authentication object → sets SecurityContext → continues chain. On any failure, writes 401 and aborts.

**Key design:**
- `extends OncePerRequestFilter` — runs exactly once per request (even on dispatch/forward)
- **NO `@Component`** — manually instantiated in SecurityConfig to prevent double-registration
- Specific catch per JwtException subtype → specific error messages (interview signal)
- `SignatureException` separately caught (in `io.jsonwebtoken.security` hierarchy, NOT caught by `JwtException` catch)
- `"ROLE_" + role` prefix added to authority (Spring convention for `hasRole()` matching)
- `authentication.setDetails(...)` BEFORE `setAuthentication(...)` — complete object before publish
- Pass-through if no Authorization header (SecurityConfig decides access, not filter)

**Exception catch order (critical):**
1. `ExpiredJwtException` → "Token Expired"
2. `SignatureException` → "Invalid Signature"
3. `IncorrectClaimException` → "Invalid Token Claim"
4. `JwtException` → "Invalid Token" (catch-all for JwtException tree)
5. `Exception` → "Authentication Failed" (catches JwksException + unexpected)

### 2.14 security/SecurityConfig.java (MT-P1 Step 6)
**Role:** Central Spring Security configuration. Defines filter chain, public endpoints, session policy, inserts our JwtAuthenticationFilter.

**Annotations:**
- `@Configuration` — Spring config class
- `@EnableWebSecurity` — activates Spring Security web filter chain
- `@EnableMethodSecurity` — **critical** — enables `@PreAuthorize` on controllers (silent-hole trap if missing)
- `@RequiredArgsConstructor` — injects JwtService + SecurityErrorResponseWriter

**Chain config:**
- `csrf.disable()` — stateless REST, no CSRF tokens needed
- `formLogin.disable()` + `httpBasic.disable()` — no HTML login forms or basic auth popups
- `sessionCreationPolicy(STATELESS)` — no HTTP session cookies; every request independent
- `permitAll` on `/actuator/health`, `/actuator/info` — for liveness/readiness probes
- `anyRequest().authenticated()` — fail-safe default; everything else requires JWT
- `addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)` — positional anchor

**What breaks without it:** No SecurityFilterChain bean → Spring Boot falls back to default auto-config → generated password + HTTP Basic prompt + filter never registered → entire MT-P1 effort wasted.

### 2.15 security/CustomAuthenticationEntryPoint.java (MT-P1 Step 7)
**Role:** Called by Spring Security when a request hits a protected endpoint without authentication. Writes 401 "Authentication Required" via SecurityErrorResponseWriter.
**Wired in:** SecurityConfig `.exceptionHandling().authenticationEntryPoint(...)`.
**Covers gap:** No-token requests used to hit Spring's default EntryPoint (plain response, wrong shape). Now returns consistent `ErrorResponse` JSON.

### 2.16 security/CustomAccessDeniedHandler.java (MT-P1 Step 7)
**Role:** Called by Spring Security when a request is authenticated but denied at URL-level (`.hasRole()` in SecurityConfig). Writes 403 "Access Denied" via SecurityErrorResponseWriter.
**Wired in:** SecurityConfig `.exceptionHandling().accessDeniedHandler(...)`.
**NOT called for:** `@PreAuthorize` method-level denials — those throw `AuthorizationDeniedException` (via AOP, post-filter) and are caught by GlobalExceptionHandler.

### 2.17 ProductController.java (MT-P1 Step 7 — modifications)
**Added in Step 7:**
- `GET /me-check` — any authenticated user; returns `{subject, role}` from SecurityContext
- `@PreAuthorize("hasRole('ADMIN')")` on POST — role-based access demonstrated
- `@PreAuthorize("hasAnyRole('USER', 'ADMIN')")` on GET /{productId} — both roles can read

**Key learning:** `hasRole()` takes ONE arg; `hasAnyRole()` takes multiple. Mixing syntax (`hasRole('A', 'B')`) causes SpEL evaluation error at runtime.

### 2.18 GlobalExceptionHandler.java (MT-P1 Step 7 — modification)
**Added in Step 7:** `@ExceptionHandler(AuthorizationDeniedException.class)` returning 403 JSON.
**Placement critical:** BEFORE the generic `@ExceptionHandler(Exception.class)` — Spring matches top-to-bottom, specific first.
**Why needed:** Spring Security 6 dual-authz architecture — method-level `@PreAuthorize` denials throw `AuthorizationDeniedException` via AOP, which bypasses filter-chain's `AccessDeniedHandler` and must be caught in `@RestControllerAdvice`.

### 2.19 common/filter/CorrelationIdFilter.java (MT-P2)

**Role:** Request-scoped correlation ID generator/extractor. Reads `X-Correlation-Id` header (or generates UUID), stores in SLF4J MDC, echoes in response header, cleans up MDC in `finally` block to prevent thread-pool reuse leaks.

**Why `@Order(HIGHEST_PRECEDENCE)`:** Must run before JwtAuthenticationFilter so auth failure logs also carry correlation ID.

**Why `OncePerRequestFilter`:** Guarantees single execution per request even on internal forwards/dispatches.

**Critical pattern:**
```java
try {
    MDC.put(KEY, correlationId);
    filterChain.doFilter(...);
} finally {
    MDC.remove(KEY);   // prevents thread-pool reuse leak
}
```

**What breaks without it:** Debug nightmare in distributed setup — logs from different requests interleave, can't correlate which log line belongs to which incoming request.

### 2.20 resources/logback-spring.xml (MT-P2)

**Role:** Dual-profile Logback config. Dev = human-readable text pattern with correlation ID. Prod = JSON structured output via LogstashEncoder.

**Key elements:**
- `<springProperty>` — bridge Spring `spring.application.name` → Logback `${appName}` variable
- `<appender name="CONSOLE">` with PatternLayoutEncoder — dev text output
- `<appender name="JSON_CONSOLE">` with LogstashEncoder — prod JSON output
- `<springProfile name="dev,default">` — dev config block
- `<springProfile name="prod">` — prod config block
- Pattern `%X{correlationId:-}` — MDC lookup in text pattern
- `<includeMdcKeyName>correlationId</includeMdcKeyName>` — MDC whitelist for JSON output

**Logger hierarchy:**
- `<root level="INFO">` — catches everything not handled
- `<logger name="com.commerce" level="DEBUG"/>` in dev — verbose for your code
- `<logger name="com.commerce" level="INFO"/>` in prod — noise control

**File name critical:** Must be `logback-spring.xml` (NOT `logback.xml`) for Spring profile support.

### 2.21 common/dto/response/ErrorResponse.java (MT-P2 modification)

**Change:** Added `correlationId` as 7th field (last). Both factory methods now read from MDC:
```java
public static ErrorResponse of(int status, String error, String message, String path) {
    String correlationId = MDC.get("correlationId");
    return new ErrorResponse(Instant.now(), status, error, message, path, null, correlationId);
}
```

**Why factory reads MDC (not caller passes):** Existing callers (GlobalExceptionHandler, SecurityErrorResponseWriter) unchanged. Automation prevents forgotten params. MDC lookup is thread-local, always correct.

**What breaks without it:** Client reporting error can't quote correlation ID → support team manually searches logs by timestamp (slow).

### 2.22 pom.xml (MT-P2 modification)

**Added:** `net.logstash.logback:logstash-logback-encoder:7.4` — provides LogstashEncoder for prod JSON log output.

### 2.23 category/ package (MT-P3 Sub-step 1)

- **CategoryEntity.java** — `@Entity`, extends BaseEntity, bidirectional `@OneToMany(mappedBy="category")` List<ProductEntity> (NO cascade — products don't share lifecycle with category). No `final` on collection — Hibernate must swap PersistentBag proxy.
- **CategoryRepository.java** — `JpaRepository<CategoryEntity, Long>` + `findByName(String)` + `existsByName(String)`. Note: typo'd as `existsByEmail` initially (copy-paste from UserRepo) — fixed.

### 2.24 ProductEntity.java modification (MT-P3 Sub-step 1)

Replaced legacy `String category` field with `@ManyToOne(fetch=LAZY, optional=false) @JoinColumn(name="category_id", nullable=false) CategoryEntity category`. `optional=false` + `nullable=false` is defense-in-depth — ORM and DB both enforce NOT NULL.

### 2.25 Flyway V2 + V3 migrations (MT-P3 Sub-step 1)

- **V2** — Creates categories table, conditional seed ("Uncategorized" only if products exist), adds nullable `category_id`, backfills, enforces NOT NULL, adds FK constraint. Uses zero-downtime 3-step pattern.
- **V3** — Drops legacy `category` VARCHAR column + its index (cleanup after V2). Example of "never edit applied migrations — add new ones" discipline.

### 2.26 ProductRepository.java additions (MT-P3 Sub-steps 2-3)

- **Inherited** `findAll(Pageable)` from JpaRepository — zero code for paginated list
- **`@Query` JPQL** — `findByPriceRange(min, max, Pageable)` — BETWEEN filter
- **`@Query` JPQL with join** — `findByCategoryName(categoryName, Pageable)` — uses `p.category.name` relationship traversal
- **`@Query` native SQL** — `searchByNameLike(q, Pageable)` — LIKE with LOWER() for case-insensitive. Includes explicit `countQuery` (mandatory for native + Page<T>)

### 2.27 ProductService + Impl additions (MT-P3 Sub-steps 2-3)

4 new methods, all with `@Transactional(readOnly=true)`:
- `getProducts(Pageable)` — basic pagination
- `findByPriceRange(min, max, Pageable)`
- `findByCategoryName(categoryName, Pageable)`
- `searchByNameLike(q, Pageable)`

All use manual PageResponse construction pattern (user preference over factory method).

### 2.28 ProductController additions (MT-P3 Sub-steps 2-3)

4 new endpoints, all with `@PreAuthorize("hasAnyRole('USER','ADMIN')")`:
- `GET /api/v1/products` — paginated list
- `GET /api/v1/products/price-range?min=X&max=Y` — price filter
- `GET /api/v1/products/category-name?categoryName=X` — category filter
- `GET /api/v1/products/by-name?q=X` — search

### 2.29 application.properties addition (MT-P3 Sub-step 2)

```properties
spring.data.web.pageable.max-page-size=100
spring.data.web.pageable.default-page-size=20
```

Caps page size (DoS protection) + sets default when client omits.

### 2.30 scripts/seed_1000_products.sql (MT-P3 Sub-step 2)

SQL seeder for pagination demo. Uses MySQL 8+ recursive CTE to generate 1000 unique product rows. Idempotent via `UNIX_TIMESTAMP()` in product names.

### 2.31 product/ProductSpecifications.java (MT-P3 Sub-step 4)

**Role:** Utility class with 4 static factory methods, each returning a `Specification<ProductEntity>` for one filter dimension. Composed via `Specification.where().and()` to build dynamic WHERE clauses.

**Methods:**
- `hasCategory(String name)` — entity path navigation `root.get("category").get("name")` auto-generates INNER JOIN
- `priceAtLeast(BigDecimal min)` — direct field, `cb.greaterThanOrEqualTo`
- `priceAtMost(BigDecimal max)` — direct field, `cb.lessThanOrEqualTo`
- `nameContains(String q)` — case-insensitive `cb.like(cb.lower(path), "%q%")`

**Design decisions:**
- `public final class` + private constructor — pure utility, no instantiation
- Each method returns `null` for absent filter value — Spring handles in composition
- SQL injection safe — bind parameters via CriteriaBuilder, never string interpolation
- Entity field names in `.get()` — JPA bridges to DB columns via `@JoinColumn`/`@Column` metadata

### 2.32 ProductRepository JpaSpecificationExecutor extension (MT-P3 Sub-step 4)

Already extended `JpaSpecificationExecutor<ProductEntity>` in Sub-step 1. Inherits `findAll(Specification, Pageable)`, `findOne(Specification)`, `count(Specification)`, etc. Zero code.

### 2.33 ProductController unified GET /products (MT-P3 Sub-step 4)

**Replaced** simple pagination endpoint with unified filterable endpoint:
```java
@GetMapping
public ResponseEntity<PageResponse<ProductResponse>> getProducts(
    @RequestParam(required = false) String categoryName,
    @RequestParam(required = false) BigDecimal minPrice,
    @RequestParam(required = false) BigDecimal maxPrice,
    @RequestParam(required = false) String q,
    @PageableDefault(size=10, page=0, sort={"createdAt","id"}, direction=ASC) Pageable pageable
) { ... }
```

**REST-ful design:** single `/products` collection endpoint, filters as query params. No separate `/filter` endpoint.

**`@PageableDefault` tie-breaker sort** by `createdAt, id` — prevents non-deterministic pagination when timestamps collide.

### 2.34 ProductRepository `@EntityGraph` addition (MT-P3 Sub-step 6)

**Change:** Overrode inherited `findAll(Specification, Pageable)` with `@EntityGraph`:
```java
@EntityGraph(attributePaths = {"category"})
@Override
Page<ProductEntity> findAll(Specification<ProductEntity> spec, Pageable pageable);
```

**Impact:** N+1 fix — queries dropped from 10 (products + 8 categories + count) to 2 (data with JOIN + count). 80% reduction.

**Why works here:** Product → Category is `@ManyToOne` (scalar association), 1 row per parent in JOIN result. Pagination preserved natively.

**Why not applicable to future `@OneToMany` scenarios** (e.g., Order → OrderItems): Collection JOIN causes row duplication, breaks pagination. Use batch-loading pattern instead (coming in order-service).

### 2.35 config/OpenApiConfig.java (MT-P5)

**Role:** Configures OpenAPI 3 metadata + global JWT Bearer security scheme for Swagger UI.

**Key elements:**
- `@Configuration` + `@Bean` returning `OpenAPI` object
- Global `SecurityRequirement` → every endpoint requires `bearerAuth` by default
- `SecurityScheme` definition: `type=HTTP, scheme=bearer, bearerFormat=JWT`
- Info: title, version, contact, license
- Public endpoints (none here) would override via `@SecurityRequirement(name = "")`

**Dependency:** `springdoc-openapi-starter-webmvc-ui:2.6.0` in pom.xml.

**SecurityConfig update:** `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` added to `permitAll()` list.

**Accessed at:**
- `GET /v3/api-docs` — machine-readable OpenAPI JSON
- `GET /swagger-ui.html` — interactive UI

### 2.36 Learnings consolidated

See `revision/MT-P1_config_binding_notes.md` for detailed notes on:
- Spring Boot's relaxed environment binding (UPPERCASE_UNDERSCORE → lowercase.dot.dash auto-mapping)
- Placeholder default pattern decision matrix (fail-fast vs sensible default)
- `.env` bash syntax gotchas (`#` not `;`)
- `@Validated` on records works correctly in Spring Boot 3.3.5

---

## Append conventions (for future MT updates)

When MT-P{N} completes:

1. Append a new section `## N. MT-P{N} — <title>` below last one
2. Each new file gets a subsection with: **Role**, **Why this MT**, **What breaks without it**
3. Update the tree at the top (new files + any moved files)
4. Update TOC at top with new section link
5. Keep **Last updated** date current

Within a long MT, append sub-step progress (like Section 2 above shows Steps 1-3 as WIP). Consolidate on MT completion.

---

## Reference

- **Identity-service-v2 codebase guide:** `../../../identity-service-v2/docs/claude/CODEBASE_GUIDE.md`
- **Identity-service-v2 MT31 (JWKS producer side):** `../../../identity-service-v2/docs/claude/revision/MT31_rs256_jwks.md`
- **Identity-service-v2 MT29 (nested @ConfigurationProperties record pattern):** `../../../identity-service-v2/docs/claude/revision/MT29_rate_limiting.md`
