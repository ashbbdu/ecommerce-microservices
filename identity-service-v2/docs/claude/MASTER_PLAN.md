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
- [x] **MT17** — `CustomAuthenticationEntryPoint` (`commence()` → 401 "Authentication Required" via SecurityErrorResponseWriter) + `CustomAccessDeniedHandler` (`handle()` → 403 "Access Denied") both `@Component` + `@RequiredArgsConstructor`. Wired via `.exceptionHandling(e -> e.authenticationEntryPoint(...).accessDeniedHandler(...))` in SecurityConfig filterChain DSL. 4-layer error consistency achieved — GlobalExceptionHandler + MT16 filter + EntryPoint + AccessDeniedHandler all produce same ErrorResponse JSON shape. Bug caught: fields injected but DSL block omitted on first pass (silent misconfiguration — Spring compile/startup OK, runtime default 403 empty body). ✅ 2026-12-03 (revision note: `revision/MT17_security_exception_handlers.md`)
- [x] **MT18** — `GET /api/v1/auth/me` with `@AuthenticationPrincipal CustomUserDetails`; `PATCH /api/v1/users/{id}/approve` with `@PreAuthorize("hasRole('ADMIN')")`; `@EnableMethodSecurity` on SecurityConfig (critical silent-hole trap); admin bootstrap via manual DB UPDATE. Order flipped from original plan — MT18 before MT17 to surface default-handler ugliness (403 empty body) as motivation for MT17. Tech debt: `/auth/**` permitAll includes `/me`, needs split to `/auth/login` only; method name copy-paste leftover in AuthController; Flyway seed migration for admin deferred to Phase 5. ✅ 2026-12-03 (revision note: `revision/MT18_me_and_admin_approve.md`)

### Phase 4 — Testing discipline — ⏸ DEFERRED (2026-12-02)
> User decision: skip isolated tests for now. Testing will be done at **ecosystem level** after microservice integration (Phase 7/8). Portfolio argument: end-to-end tests across services > isolated unit tests.
- [ ] ~~**MT19**~~ — Unit tests for `UserServiceImpl`, `AuthServiceImpl` (Mockito) — deferred
- [ ] ~~**MT20**~~ — `@WebMvcTest` for `AuthController` with `MockMvc` + `jsonPath` — deferred
- [ ] ~~**MT21**~~ — `@DataJpaTest` for `UserRepository` with Testcontainers MySQL — deferred
- [ ] ~~**MT22**~~ — End-to-end integration test with Testcontainers — deferred

### Phase 5 — Operability
- [ ] **MT23** — `CorrelationIdFilter` + MDC + JSON logback
- [ ] **MT24** — Micrometer counters + `/actuator/prometheus`
- [ ] **MT25** — springdoc-openapi; `OpenApiConfig`; annotate controllers
- [ ] **MT26** — Spring profiles: `application-prod.properties` with env-var secrets
- [ ] **MT27** — Multi-stage Dockerfile + docker-compose with MySQL

### Phase 6 — Microservice citizenship (the critical ones)
- [ ] **MT28** — Refresh token flow (opaque UUID + SHA-256 hash + rotation + DB-backed revocation)
- [ ] **MT29** — Rate limiting on `/login` and `/register`
- [ ] **MT30** — Publish `UserRegistered` event via outbox pattern
- [ ] **MT31** — RS256 + JWKS (private/public key loading, signing with RS256, JWKS controller, kid header) — **this unblocks catalog Phase 3**

### Phase 7 — Microservice integration (post-identity-v2 completion) — planned 2026-12-02
- [ ] Resume `product-service` (currently at ~MT10 state) — add `SecurityConfig` + JWT validation filter (reuses identity's JWT secret via shared config; validation-only, no issuance)
- [ ] Protect product endpoints via JWT; verify user context propagates
- [ ] Decide service discovery pattern: direct URLs (simplest) vs Eureka vs API Gateway — deferred to phase start
- [ ] (Optional) order-service, cart-service — new builds

### Phase 8 — Cross-service testing — planned 2026-12-02
- [ ] Unit + integration tests across identity + product (+ others)
- [ ] Testcontainers for end-to-end scenarios
- [ ] This replaces original Phase 4 (deferred)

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
