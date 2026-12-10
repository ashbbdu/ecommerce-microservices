---
name: Identity Service v2 — Rebuild MASTER PLAN
description: Full rebuild of identity-service from scratch at catalog teach-mode depth. Original identity-service/ kept untouched for reference. Mirrors original MT breakdown.
type: project
---

# Identity Service v2 — Rebuild Plan

**Started:** 2026-11-28
**Target completion:** 2026-12-01 (~2-3 days focused work)
**Catalog paused at:** MT10 ✅ (Phase 2 done); resumes with MT11 after v2 Phase 6 complete
**Original for reference:** `../../../identity-service/` (do not touch)
**Teach mode:** catalog-level Hinglish depth per MT

---

## MT breakdown (mirrors original)

### Phase 1 — Foundations
- [x] **MT1** — Project scaffolding: `pom.xml`, `IdentityServiceApplication`, Maven wrapper, smoke test. ✅ 2026-11-28 (revision note: `revision/MT1_project_scaffolding.md`). Carry-forward: `.gitignore` to be added.
- [x] **MT2** — Config layering: base (`spring.application.name=identity-service`, `server.port=8081`, `spring.profiles.active=dev`, `spring.jpa.open-in-view=false`) + dev (DEBUG log levels) + prod (INFO log overrides + placeholder env-var comments). Caught typo `spring.profiles.activate` → `active`. ✅ 2026-11-28 (revision note: `revision/MT2_config_layering.md`)
- [x] **MT3** — JPA + MySQL driver deps added; DataSource config (URL to `identity_v2` DB — Option A, original `identity` untouched); `@EnableJpaAuditing` on main class; `BaseEntity` with `@Id`+`@GeneratedValue(IDENTITY)` + Spring Data `@CreatedDate`/`@LastModifiedDate` + `@EntityListeners(AuditingEntityListener.class)`. HikariPool connects cleanly. ✅ 2026-11-28 (revision note: `revision/MT3_base_entity_and_auditing.md`)
- [x] **MT4** — Flyway V1 migration: `users` table (9 columns: id, email, password_hash, first_name, last_name, role, enabled with default FALSE, created_at/updated_at DATETIME(6); named constraints `pk_users` + `uk_users_email`; utf8mb4 + InnoDB). Flyway `flyway-core` + `flyway-mysql` deps + base properties. ✅ 2026-11-28 (revision note: `revision/MT4_flyway_v1_migration.md`)
- [x] **MT5** — `common/` layer: `BusinessException` (abstract) + `ResourceNotFoundException` + `ResourceAlreadyExistsException`; `ErrorResponse` record (2 `of` factories); `PageResponse<T>` generic record (`from(Page<T>)`); `GlobalExceptionHandler` with 6 handlers (404/409/400×3/500 with generic safety net message). Added `spring-boot-starter-validation` dep. Mirrors original identity-service pattern. ✅ 2026-11-28 (revision note: `revision/MT5_common_layer.md`)

### Phase 2 — User + Auth happy path
- [x] **MT6** — `Role` enum (USER/ADMIN) + `UserEntity extends BaseEntity` with 6 fields (email, passwordHash, firstName, lastName, role via `@Enumerated(EnumType.STRING)`, enabled with field-level `@Setter` only). Lombok: `@Getter` + `@Builder` + `NoArgsConstructor(PROTECTED)` + `AllArgsConstructor(PRIVATE)`. Hibernate schema validation passed. ✅ 2026-11-29 (revision note: `revision/MT6_user_entity.md`)
- [x] **MT7** — `UserRepository extends JpaRepository<UserEntity, Long>` + `Optional<UserEntity> findByEmail(String)` + `boolean existsByEmail(String)`. Interface-only; Spring Data generates proxy via `SimpleJpaRepository` backing. ✅ 2026-11-29 (revision note: `revision/MT7_user_repository.md`)
- [x] **MT8** — DTOs as records: `CreateUserRequest` (@NotBlank/@Email/@Size + `toString()` override excluding password for log-leak protection) + `UserResponse` (8 fields: id/email/firstName/lastName/role/enabled/createdAt/updatedAt, no passwordHash). Carry-forward: password `max=255` vs message "between 8 and 100" mismatch (BCrypt 72-byte truncation gotcha). ✅ 2026-11-29 (revision note: `revision/MT8_dtos_request_response.md`)
- [x] **MT9** — `UserService` (interface) + `UserServiceImpl` (`@Service` + `@RequiredArgsConstructor` + `@Transactional` + constructor-injected `UserRepository`/`UserMapper`/`PasswordEncoder`) + `UserMapper` (`@Component`, `toEntity(request, hashedPassword)` + `toResponse(entity)`) + `config/PasswordEncoderConfig` (`@Bean BCryptPasswordEncoder` returning `PasswordEncoder` interface type). Added `spring-boot-starter-security` dep. Learning moments: interface method `public` redundant (implicit) but impl class `public` mandatory (Java access-narrowing rule); BCrypt 72-byte truncation reinforced; register flow: `existsByEmail` → `passwordEncoder.encode` → mapper.toEntity → save → toResponse. ✅ 2026-11-29 (revision note: `revision/MT9_service_and_mapper.md`)
- [x] **MT10** — `UserController` with `POST /api/v1/users/register` endpoint (`@Valid @RequestBody CreateUserRequest`, 201 Created + Location header via `ServletUriComponentsBuilder`). Endpoint returns 401 by default (security starter auto-config) — expected, MT11 fixes with `permitAll`. Carry-forward: Location URL path bug (`fromCurrentRequest` produces `/register/{id}` — fix to `fromCurrentContextPath + explicit path`); password `toString()` leak test deferred to MT11 post-verification; stray `HttpStatus` import. ✅ 2026-11-29 (revision note: `revision/MT10_user_controller.md`)
- [x] **MT11** — Minimal `SecurityConfig` with `@EnableWebSecurity` + `SecurityFilterChain` bean (modern Spring Security 6 pattern); CSRF/formLogin/httpBasic disabled; STATELESS sessions; permitAll `/api/v1/users/register` + `/actuator/health`, `anyRequest().authenticated()` catch-all. Phase 2 register endpoint fully functional (201/409/400). Location URL fixed via `fromCurrentContextPath()`. Password toString leak test executed. Carry-forward: generated security password log persists until MT12 UserDetailsService defined; unused HttpStatus import in UserController. ✅ 2026-11-29 (revision note: `revision/MT11_security_config_minimal.md`)
- [x] **MT12** — `CustomUserDetails implements UserDetails` (adapter wrapping `UserEntity`, `"ROLE_"` prefix in authorities, 3 non-expired booleans hardcoded `true`, `isEnabled()` → entity field, `getUser()` exposed for MT18) + `CustomUserDetailsService implements UserDetailsService` (`@Service`, `findByEmail`, throws `UsernameNotFoundException` — not `ResourceNotFoundException` to prevent email enumeration). Side effect: Spring Boot's "generated security password" log auto-disappeared (as predicted). Carry-forward: unused `ResourceNotFoundException` import in service file. ✅ 2026-11-29 (revision note: `revision/MT12_custom_user_details.md`)
- [x] **MT13** — Login flow infrastructure: `LoginRequest` (with `toString()` password-safe) + `LoginResponse` (accessToken + user) + `AuthService` interface + `AuthServiceImpl` (using `AuthenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(...))`) + `AuthController` POST `/api/v1/auth/login`. SecurityConfig updated: `AuthenticationManager` bean exposed + `/api/v1/auth/**` permitAll. UserMapper updated: `toLoginResponse(accessToken, user)`. accessToken placeholder (`"eyz..."`) — MT14 wires real JWT via JwtService. Carry-forward nits: unused LoginRequest import in UserMapper, redundant `@Transactional` on login, variable naming `UserEntity response` → should be `user`. ✅ 2026-11-29 (revision note: `revision/MT13_login_endpoint.md`)

### Phase 3 — JWT (branch-by-branch)
- [x] **MT14** — `config/JwtProperties` record (`@ConfigurationProperties(prefix="jwt")` + `@Validated` + `@Size(min=32)`, `Duration expiration`, `issuer`) + `security/jwt/JwtService` (`@PostConstruct initKeys` building SecretKey via `Keys.hmacShaKeyFor`; `issueToken(UserDetails)` with sub/iss/iat/exp/role claims; `extractSubject/Expiration/Role` repetitive extractors; `isTokenValid` subject-match). pom.xml: jjwt-api + jjwt-impl (runtime) + jjwt-jackson (runtime) + configuration-processor. Main class: `@EnableConfigurationProperties(JwtProperties.class)`. AuthServiceImpl: placeholder `"eyz..."` → `jwtService.issueToken(user)`. Minimal JWT (sub/iss/iat/exp/role); firstName/lastName removed per industry best practice. jjwt auto-selected HS512 because key is 64 bytes (will migrate to RS256 in MT31). ✅ 2026-11-30 (revision note: `revision/MT14_jwt_service.md`)
- [x] **MT15** — `security/jwt/JwtAuthenticationFilter` skeleton (`extends OncePerRequestFilter`, `@RequiredArgsConstructor` + 3 final deps — JwtService, UserDetailsService, SecurityErrorResponseWriter; `doFilterInternal` pass-through). NO `@Component` (avoids double registration). `security/SecurityErrorResponseWriter` (`@Component`, ObjectMapper-injected, writes ErrorResponse JSON to servlet response — MT5 shape parity with GlobalExceptionHandler). SecurityConfig: `@RequiredArgsConstructor` + 3 new injections + manual `new JwtAuthenticationFilter(...)` + `addFilterBefore(..., UsernamePasswordAuthenticationFilter.class)`. ✅ 2026-11-30 (revision note: `revision/MT15_jwt_filter_skeleton.md`)
- [x] **MT16a-k** — 11 branches of filter COMPLETE ✅: a (null/blank header → pass-through), b (non-Bearer scheme → 401), c (empty token → 401), d (ExpiredJwtException → 401 "Token Expired"), e (JwtException + IllegalArgumentException multi-catch → 401 "Invalid Token", ~12 jjwt types), f (null/blank subject → 401), g (null-exp policy → 401, OWASP A01), h (`loadUserByUsername` + UsernameNotFoundException → 401 "User not found"; stateless+stateful hybrid), i (4 account status checks → distinct 401 messages; continuous enforcement; "Non" naming trap), j (subject vs userDetails.getUsername() mismatch → 401 "Invalid principal"; CVE-2020-9484 adjacent), **k (HAPPY PATH: `UsernamePasswordAuthenticationToken.authenticated()` 3-arg factory + `setDetails(WebAuthenticationDetailsSource.buildDetails(request))` + `SecurityContextHolder.getContext().setAuthentication()` → downstream AuthorizationFilter / @PreAuthorize / @AuthenticationPrincipal read thread-local; SecurityContextPersistenceFilter auto-clears at request end; credentials=null post-auth)**. JWT authentication fully functional end-to-end. ✅ 2026-12-02 (revision note: `revision/MT16_jwt_filter_branches.md`)
- [x] **MT17** — `CustomAuthenticationEntryPoint` (`commence()` → 401 "Authentication Required") + `CustomAccessDeniedHandler` (`handle()` → 403 "Access Denied") both `@Component`, wired via `.exceptionHandling(...)` in SecurityConfig. **Additional: `GlobalExceptionHandler.handleAccessDenied(AccessDeniedException)` added** — required because Spring Security 6 has dual-authz: URL `.hasRole()` denials go through filter-chain `AccessDeniedHandler`, but `@PreAuthorize` denials throw `AuthorizationDeniedException` via AOP post-filter-chain → bubble past DispatcherServlet → must be caught in `@RestControllerAdvice`. 5-layer error consistency achieved. Bugs caught: (1) `.exceptionHandling(...)` DSL block omitted on first pass; (2) `@PreAuthorize` denial bypasses CustomAccessDeniedHandler (dual-authz architecture); (3) `java.nio.file.AccessDeniedException` wrong-import trap. ✅ 2026-12-03 (revision note: `revision/MT17_security_exception_handlers.md`)
- [x] **MT18** — `GET /api/v1/auth/me` with `@AuthenticationPrincipal CustomUserDetails`; `PATCH /api/v1/users/{id}/approve` with `@PreAuthorize("hasRole('ADMIN')")`; `@EnableMethodSecurity` on SecurityConfig (critical silent-hole trap); admin bootstrap via manual DB UPDATE. Order flipped from original plan — MT18 before MT17 to surface default-handler ugliness (403 empty body) as motivation for MT17. Tech debt: `/auth/**` permitAll includes `/me`, needs split to `/auth/login` only; method name copy-paste leftover in AuthController; Flyway seed migration for admin deferred to Phase 5. ✅ 2026-12-03 (revision note: `revision/MT18_me_and_admin_approve.md`)

### Phase 4 — Testing discipline — ⏸ DEFERRED (2026-12-02)
> User decision: skip isolated tests for now. Testing will be done at **ecosystem level** after microservice integration (Phase 7/8). Portfolio argument: end-to-end tests across services > isolated unit tests.
- [ ] ~~**MT19**~~ — Unit tests for `UserServiceImpl`, `AuthServiceImpl` (Mockito) — deferred
- [ ] ~~**MT20**~~ — `@WebMvcTest` for `AuthController` with `MockMvc` + `jsonPath` — deferred
- [ ] ~~**MT21**~~ — `@DataJpaTest` for `UserRepository` with Testcontainers MySQL — deferred
- [ ] ~~**MT22**~~ — End-to-end integration test with Testcontainers — deferred

### Phase 5 — Operability
- [x] **MT23** — `CorrelationIdFilter` (@Component + @Order HIGHEST_PRECEDENCE, reads/generates `X-Correlation-Id`, puts in MDC, echoes in response header, `try/finally` cleanup) + `logback-spring.xml` (dev text pattern + prod JSON via logstash-logback-encoder, Spring profile-aware) + `ErrorResponse` record updated with `correlationId` field read from MDC. Bug caught: wrong MDC key in remove call. ✅ 2026-12-05 (revision note: `revision/MT23_correlation_id_mdc_logback.md`)
- [x] **MT24** — Micrometer + Prometheus (BASIC). 2 deps (`spring-boot-starter-actuator` + `micrometer-registry-prometheus` runtime). `AuthMetrics` bean with 3 pre-registered Counters (login success/failure, user registered). Auto-generated `http.server.requests` Timer with quantile histograms (p50/p95/p99). Properties for exposure + application tag. SecurityConfig `/actuator/**` permitAll (dev). Bugs caught: exposure property missing (500 NoResourceFoundException), success counter never wired, Spring Security blocking actuator. ✅ 2026-12-05 (revision note: `revision/MT24_micrometer_prometheus.md`)
  - **🔁 MT24-REVISIT (after MT31):** Enrich metrics with tag-based dimensions (`reason` tag on login failure for attack pattern detection, `role` tag on success), add `@Timed` on specific critical service methods, restrict actuator endpoints with Spring Security (prod hardening — not permitAll), add Grafana dashboard JSON exports + alert rules config (`rate(auth_login_failure_total[5m]) > 100` for brute-force detection), integrate with Phase 9 MT34 Prometheus+Grafana docker-compose stack, add metrics for refresh tokens (MT28), rate limit hits (MT29), outbox publish rate (MT30), JWKS rotation events (MT31).
- [x] **MT25** — `springdoc-openapi-starter-webmvc-ui:2.6.0` (verified Spring Boot 3.3.x compat), `OpenApiConfig` bean (Info metadata + Bearer SecurityScheme + global SecurityRequirement), controllers annotated with `@Tag` + `@Operation(summary)` + `@SecurityRequirement(name="")` on public endpoints. SecurityConfig permits swagger URLs. Interactive Swagger UI at `/swagger-ui.html` + machine-readable `/v3/api-docs`. Also added `AuthenticationException` handler to GlobalExceptionHandler (login wrong-password 500→401 fix). `/me` endpoint refactored from AuthController to UserController (MT18 tech debt resolved). Pending polish: `@Operation(summary)` on `/login`, `@SecurityRequirement(name="")` on login+register. ✅ 2026-12-06 (revision note: `revision/MT25_openapi_swagger.md`)
- [x] **MT26** — 12-Factor Config. `${ENV_VAR}` placeholder pattern everywhere; secrets no-default (fail-fast), non-secrets with defaults (`${SERVER_PORT:8081}`). Prod hardening: Swagger disabled, Actuator minimized to health+prometheus, health show-details=never, Hibernate WARN. Local workflow via `source .env`. `.env` git-ignored, `.env.example` committed template. SOC2/PCI/HIPAA ready. ✅ 2026-12-06 (revision note: `revision/MT26_prod_profile_env_vars.md`)
- [~] **MT27** — **DEFERRED 2026-12-07** to Phase 7 tail. Rationale: single-service Dockerization has weak interview narrative; multi-service compose (identity + product + order + notification + chat + Kafka + MySQL) after Phase 7 = genuine microservice orchestration demo. Same total effort either way. Will execute as full ecosystem containerization after all 5 services + Kafka built.

### Phase 6 — Microservice citizenship (the critical ones)
- [x] **MT28** — Refresh token flow: `refresh_tokens` table (V2 migration) with family_id + parent_token_id for rotation lineage; RefreshTokenEntity with LAZY ManyToOne user + self-referencing parent; RefreshTokenServiceImpl with SHA-256 hashing + SecureRandom 32-byte base64 tokens + rotation + reuse detection; POST /auth/refresh (rotates) + POST /auth/logout (revokes) endpoints. 12 bugs caught in review (CHAR vs VARCHAR schema mismatch, AUTOINCREMENT typo, parent NOT NULL breaking root tokens, double-hashing newRawToken, wrong parent reference, missing revoke, returning old token, check order masking reuse detection, UserDetails cast, LazyInitException on refresh, logout path mismatch). Deferred: family-wide invalidation on reuse (currently just throws 401), logout-all-devices, cleanup job. ✅ 2026-12-08 (revision note: `revision/MT28_refresh_tokens.md`)
- [x] **MT29** — Per-IP token bucket rate limiting. Dependencies: `bucket4j_jdk17-core:8.23.0` + `caffeine:3.3.1`. `RateLimitProperties` nested record (@Validated + @NotNull @Min(1) Integer + Duration) binds `rate-limit.{login,register,refresh}.{capacity,refill-tokens,refill-duration}`. `BucketRegistry` with 3 separate Caffeine caches (maximumSize 10K + expireAfterAccess 1h) atomic get-or-create via `cache.get(key, mappingFunction)`. `RateLimitFilter` at HIGHEST_PRECEDENCE+10 runs right after CorrelationIdFilter, POST-only, selects bucket by URI, `tryConsumeAndReturnRemaining(1)` → ConsumptionProbe for Retry-After nanos. 429 response via SecurityErrorResponseWriter reuse. Limits: login 5/min, register 3/hour (anti-spam), refresh 20/min. Design decisions: 3 caches (cleaner API vs compound key), refillGreedy (smoother), POST-only (skip OPTIONS preflight), Integer+@Validated (fail-fast vs primitive int silent-0 default). Deferred to Phase 9: X-Forwarded-For parsing, Redis-backed distributed buckets, metrics counters, admin whitelist. ✅ 2026-12-09 (revision note: `revision/MT29_rate_limiting.md`)
- [~] **MT30** — **DEFERRED 2026-12-07** to Phase 7 (with order-service build). Rationale: outbox pattern's value requires a real event consumer; identity-only outbox = "logging to a table." With Phase 7's notification-service consuming `UserRegistered` + `OrderPlaced` events via Kafka, end-to-end event-driven flow becomes demonstrable. Will execute MT30 for identity + order together when building order-service, with notification-service as consumer.
- [x] **MT31** — RS256 asymmetric signing + JWKS endpoint. RSA 2048-bit key pair via openssl → `keys/private_key.pem` + `keys/public_key.pem` (git-ignored). `JwtProperties` updated (removed secret, added privateKeyPath + publicKeyPath + kid). `KeyLoader` @Configuration bean loads PEM files → RSAPrivateKey + RSAPublicKey via KeyFactory + PKCS8/X.509 KeySpec. `JwtService` migrated from HS256 to `Jwts.SIG.RS256` with `.header().keyId(kid).and()` adding kid to JWT header; verification uses publicKey. `JwksController` exposes `/.well-known/jwks.json` (RFC 7517 JWK format with kty/kid/use/alg/n/e; RFC 8615 well-known URI) — public endpoint via SecurityConfig permitAll + @SecurityRequirement(name=""). End-to-end verified: login issues RS256+kid JWT, protected endpoints verify with public key locally, JWKS endpoint returns valid JWK with 342-char base64 modulus + AQAB exponent (65537). Foundation for Phase 7 cross-service auth. Deferred: multi-key JWKS during rotation, automated rotation scheduler, Vault/KMS integration (Phase 9). ✅ 2026-12-11 (revision note: `revision/MT31_rs256_jwks.md`)

### Phase 7 — FULL SCOPE (Option 3) LOCKED 2026-12-11 — 4 sub-phases over 19 weeks
> Scope: 5-service ecosystem + critical Spring Boot enhancements + Spring Cloud + Kubernetes + interview prep.
> **Total effort:** ~276h over 19 weeks (2026-12-11 → 2027-04-20). Capacity @ 15h/week = ~285h.
> **Interview-ready milestone:** Mar 12, 2027 (end Phase 7B). Start applying Mar 12.
> Risk fallback: if 7A overruns >15%, drop Spring Cloud from 7C. Never cut 7B.

### Phase 7A — Core Services (Weeks 1-10, ~147h) → done Feb 19 2027

**Product-service (~22h):**
- [ ] `SecurityConfig` + `JwtAuthenticationFilter` (validation-only, JWKS-based public key fetch)
- [ ] Spring Security starter + jjwt + JWK verification via identity's `/.well-known/jwks.json`
- [ ] Finish remaining product CRUD endpoints
- [ ] Role-based protection via `@PreAuthorize` (admin for create/update/delete, user for read)
- [ ] `CorrelationIdFilter` (reuse pattern from identity MT23)
- [ ] Integration testing with identity-service

**Order-service (~27h — NEW BUILD):**
- [ ] Scaffolding + pom + Flyway + BaseEntity
- [ ] `OrderEntity` (one-to-many `OrderItemEntity`) + `OrderStatus` state machine (PENDING→CONFIRMED→SHIPPED→DELIVERED/CANCELLED)
- [ ] `BigDecimal` for currency handling
- [ ] Repository + Service + Mapper
- [ ] `POST /orders` — validates stock via HTTP call to product-service, reserves inventory, creates order record
- [ ] `GET /orders/my` (user's orders only) + `GET /orders/{id}` (owner or admin)
- [ ] `GET /orders` admin-only
- [ ] JWT validation via JWKS (reuse product pattern)
- [ ] Publish `OrderPlaced` event via outbox
- [ ] `${PRODUCT_SERVICE_URL}` + Authorization + correlation ID propagation on outbound calls

**Notification-service (~32h — NEW BUILD):**
- [ ] Scaffolding + pom + Kafka consumer deps
- [ ] Kafka consumers for `user.registered`, `order.placed`, `order.status.changed`
- [ ] Email/SMS mock senders (log + DB record)
- [ ] Idempotency via event ID tracking
- [ ] DLQ for poison messages
- [ ] Manual offset commit + error handling

**Chat-service (~27h — NEW BUILD):**
- [ ] Scaffolding + Flyway + `ChatMessageEntity` + `ChatRoomEntity`
- [ ] `@EnableWebSocketMessageBroker`, STOMP + SockJS
- [ ] JWT handshake auth (HandshakeInterceptor + ChannelInterceptor)
- [ ] Chat room pattern (`/topic/room/{roomId}` broadcast via SimpMessagingTemplate)
- [ ] History persistence + `GET /rooms/{id}/history`, `POST /rooms`, `POST /rooms/{id}/members`
- [ ] Kafka presence events (`user.online` / `user.offline`)
- [ ] Mock HTML+JS client for manual testing

**MT30 outbox (~17h):**
- [ ] `outbox_events` table in identity + order DBs
- [ ] Transactional outbox write on user.registered + order.placed
- [ ] Scheduled relay to Kafka
- [ ] Idempotency marker (published_at)
- [ ] notification-service as real consumer

**MT27 Dockerization (~22h):**
- [ ] Dockerfile per service (multi-stage build, slim base image)
- [ ] docker-compose.yml: all 5 services + Kafka (KRaft) + MySQL (5 DBs)
- [ ] Env var wiring + depends_on + healthchecks
- [ ] Networks + volumes
- [ ] Startup verification (full stack boot test)

---

### Phase 7B — CRITICAL Spring Boot Enhancements (Weeks 11-13, ~38h) → done Mar 12 2027 ⭐ INTERVIEW-READY

- [ ] **Testcontainers testing (~20h)** — repository `@DataJpaTest` + integration tests on 3-5 critical flows per service (auth, order placement, Kafka event propagation)
- [ ] **Redis caching (~5h)** — product-service: cache product lookups with Spring Cache abstraction + Redis backing, TTL + eviction on update
- [ ] **Resilience4j (~3h)** — circuit breaker + retry on order→product HTTP call, fallback behavior documented
- [ ] **MT24 metrics revisit (~5h)** — enrich counters: `refresh.rotate.success`, `refresh.reuse.detected`, `rate.limit.hit{endpoint}`, `outbox.publish.success`, `jwks.key.served`; add `reason` tag on login failures
- [ ] **Theory drill (~5h)** — transaction propagation flows, AOP mechanics (JDK proxy vs CGLIB), saga pattern articulation — no code, concept consolidation only

---

### Phase 7C — High-Value Bonus (Weeks 14-17, ~61h) → done Apr 9 2027

- [ ] **Spring Cloud Config Server + Eureka (~18h)** — centralized config, encryption, service registry; replace hardcoded URLs
- [ ] **Spring Cloud Gateway (~18h)** — single entry point; routes via Eureka; filter chain (correlation ID, JWT, rate limit at gateway)
- [ ] **Kubernetes (~25h)** — manifests for all services + Kafka + MySQL; deploy to minikube/K3s; Deployments, Services, ConfigMaps, Secrets, Ingress; health/readiness probes

**Downgraded from original Phase 9 in Option 3 lock:** GraphQL, gRPC, Kafka-deep (Streams/exactly-once). Can be added post-interview if feedback demands.

---

### Phase 7D — Interview Final Prep (Weeks 18-19, ~30h) → done Apr 20 2027

- [ ] **STAR stories (~5h)** — behavioral prep drafted from 5-service project
- [ ] **Mock interviews (~15h)** — 5-7 sessions (DSA + system design + behavioral)
- [ ] **Resume polish + application round (~5h)** — target Indian product cos
- [ ] **Portfolio README + architecture diagram (~5h)** — visual explanation for recruiters

### Phase 8 — ABSORBED INTO 7B (2026-12-11 Option 3 lock)
> Testcontainers + integration tests now sit inside Phase 7B's ~20h "Testcontainers testing" block alongside the other critical enhancements.

---

### Phase 8.5 — ABSORBED INTO 7A (chat-service now part of 7A service build loop)
> User-requested 5th service after main things complete. WebSocket + STOMP protocol depth. Natural fit before Phase 9 cloud-native work.
> **Estimated effort:** ~25h

- [ ] **chat-service scaffolding** — pom + Flyway + BaseEntity + `ChatMessageEntity` + `ChatRoomEntity`
- [ ] **Spring WebSocket config** — `@EnableWebSocketMessageBroker`, STOMP endpoint registration, SockJS fallback for older browsers
- [ ] **JWT authentication at handshake** — custom `HandshakeInterceptor` + `ChannelInterceptor` to validate Bearer token during WebSocket connection; set authenticated Principal
- [ ] **Chat room pattern** — users subscribe to `/topic/room/{roomId}`; messages broadcast via `SimpMessagingTemplate`
- [ ] **Chat history persistence** — save every message to DB for replay
- [ ] **REST endpoints** — `GET /rooms/{id}/history`, `POST /rooms` (create), `POST /rooms/{id}/members`
- [ ] **Presence via Kafka** — publish `user.online` / `user.offline` events; notification-service can consume
- [ ] **Mock HTML+JS client** for manual testing (simple chat UI)
- [ ] **Scaling discussion** — STOMP broker options (in-memory vs RabbitMQ relay vs Redis pubsub), sticky session challenges, horizontal scaling patterns — concept only, not implemented

**Why WebSocket specifically:**
- Interview asked ~15-20% of time for backend SDE2
- Real-time use case concrete (chat is universally understood)
- Different protocol paradigm (stateful connection vs stateless HTTP)
- Demonstrates handling long-lived connections + async messaging

### Phase 9 — SUPERSEDED BY 7C (2026-12-11 Option 3 lock)
> Original Phase 9 7-MT lineup collapsed to 3 MTs (Config+Eureka, Gateway, K8s) inside Phase 7C. GraphQL/gRPC/Kafka-deep downgraded — add post-interview only if feedback demands.

### Phase 9 — Original lineup (archived for reference)
> User confirmed DSA + System Design on separate track. Remaining project capacity (~106h / 7 weeks) allocated to high-interview-value advanced topics.
> **Phase 9 estimated effort:** ~106h over ~7 weeks.
> **Execution order chosen for dependency chain** (Config → Eureka → Gateway uses the first two; Kafka deep enhances existing notification-service; Kubernetes is last because it packages everything built so far).

- [ ] **MT32** — **Spring Cloud Config Server** (~12h) — centralized config repository, encrypt secrets, refresh via `/actuator/refresh`, Git-backed config
- [ ] **MT33** — **Spring Cloud Eureka** (~10h) — service registry + discovery client; replaces hardcoded URLs in order→product calls; self-registration via config server
- [ ] **MT34** — **Spring Cloud Gateway** (~18h) — single entry point for all services; route definitions; filter chain (correlation ID injection, JWT verification at gateway, rate limiting); CORS; load balancing via Eureka integration
- [ ] **MT35** — **Kafka deep** (~15h) — Streams API basics for notification aggregation, proper partition strategy, consumer group rebalancing, exactly-once semantics, manual offset commit, DLQ with sophisticated retry/backoff, Kafka UI (Conduktor/Kafka UI) for observability
- [ ] **MT36** — **GraphQL** (~18h) — Spring for GraphQL on product-service alongside existing REST (not replacement); schema + resolvers + mutations; N+1 problem via DataLoader; integration with existing JWT security
- [ ] **MT37** — **gRPC inter-service** (~12h) — convert order→product HTTP call to gRPC; proto file definition; Spring Boot gRPC server/client starters; interceptors for auth context propagation
- [ ] **MT38** — **Kubernetes deployment** (~28h) — write k8s manifests (Deployment, Service, ConfigMap, Secret, Ingress) for all 4 services + Kafka + MySQL; deploy to local minikube or K3s; health/readiness probes; HPA basics; kubectl workflow

**Phase 9 total: ~113h (tight on buffer; expect some topic to overrun — swap/skip is OK)**

### Phase 9 — EXPLICITLY DEFERRED (not in current plan)

> Will NOT be covered during current plan. Post-interview revisit trigger: specific interview feedback requires one of these.

- **Reactive WebFlux + R2DBC** — niche paradigm, 22h for marginal interview value
- **Elasticsearch integration** — only critical for search-heavy companies (Swiggy, Flipkart)
- **Spring Batch** — fintech-specific (Razorpay, PhonePe)
- **RabbitMQ deep internals** — Kafka knowledge transfers ~70%; incremental value low
- **Multi-tenancy patterns** — niche, discussion-level only
- **Service mesh (Istio/Linkerd)** — infrastructure concern, architecture-level enough
- **Kafka Schema Registry (Avro)** — covered as concept during MT35, not implemented

---

## Session log

### 2026-11-28 (rebuild start + MT1 done)
- User chose Option A: full rebuild at catalog teach depth
- Folder convention: `identity-service-v2/` (new, primary); `identity-service/` (original, reference only)
- MT1 complete: pom, Application class, test class, Maven wrapper — all clean, test green
- Carry-forward: `.gitignore` to add; `.idea`/`*.iml` patterns essential before next commit
- Folder naming friction: initial typo "identity-serivce-v2" renamed to correct "identity-service-v2"; earlier docs lost in rename, recreated
- Next: MT2 (config layering, port 8081)

---

## Reference files

- Original identity MASTER_PLAN: `../../../identity-service/docs/claude/MASTER_PLAN.md`
- Original per-MT notes: `../../../identity-service/docs/claude/notes/`
- Catalog revision pattern (to mirror): `../../identity-service/docs_product/claude/revision/`
- Memory: `feedback_identity_rebuild.md`, `feedback_catalog_teach_mode.md`, `feedback_hinglish_explanations.md`, `feedback_one_note_per_mt.md`
