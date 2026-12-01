# Identity Service v2 — Revision Notes (Hinglish)

> Revision notes for identity-service rebuild. **One file per MT.** Same convention as catalog revision notes.

**Started:** 2026-11-28
**Convention:** `MT{N}_{slug}.md` — one file per micro-task.

---

## Notes by MT

| MT | File | Topics | Status |
|---|---|---|---|
| **MT1** | [MT1_project_scaffolding.md](MT1_project_scaffolding.md) | `@SpringBootApplication` meta-annotation recap, package-placement trap, `SpringApplication.run()` flow, Maven Wrapper. Rebuild-specific: artifactId `identity-service-v2`, package `com.commerce.identity`, reference-forward to catalog MT1 for first-encounter depth | ✅ |
| **MT2** | [MT2_config_layering.md](MT2_config_layering.md) | Profile-based config layering + why each property (app name, port 8081, `profiles.active=dev`, OSIV disable, package-scoped DEBUG logging), typo pitfall patterns, boot-log verification discipline | ✅ |
| **MT3** | [MT3_base_entity_and_auditing.md](MT3_base_entity_and_auditing.md) | JPA dep + MySQL driver (runtime scope), DataSource config, `@EnableJpaAuditing` + `@EntityListeners` pair pattern, `@MappedSuperclass` entity inheritance, Spring Data vs Hibernate auditing paths, `@Column(updatable=false)` immutability, MySQL 8 minimal URL (no `useSSL`), DB separation strategy (identity_v2) | ✅ |
| **MT4** | [MT4_flyway_v1_migration.md](MT4_flyway_v1_migration.md) | Flyway versioned migrations, `flyway_schema_history`, checksum immutability, schema ownership (Flyway OR Hibernate never both), users table column design (VARCHAR sizing, password_hash buffer, role as STRING vs INT/ENUM, enabled DEFAULT FALSE admin-approval pattern, DATETIME(6) precision, utf8mb4 vs legacy utf8), named constraints convention | ✅ |
| **MT5** | [MT5_common_layer.md](MT5_common_layer.md) | Custom exception hierarchy + abstract `BusinessException`, `@RestControllerAdvice` for centralized handling, exception resolution order (most-specific-first, Exception safety net last), Java records for DTOs, generics in `PageResponse<T>`, static factory conventions (`of` vs `from`), two validation code paths (MethodArgumentNotValid vs ConstraintViolation), 500-response security (generic message), `spring-boot-starter-validation` opt-in dep, log level strategy (WARN business / ERROR unhandled) | ✅ |
| **MT6** | [MT6_user_entity.md](MT6_user_entity.md) | First business entity, `Role` enum + `@Enumerated(EnumType.STRING)` vs ORDINAL anti-pattern, selective field-level `@Setter` (on `enabled` only), `@Builder` for construction vs `@Setter` for mutation (JPA managed-entity dirty tracking), field name `passwordHash` not `password`, primitive `boolean` vs `Boolean` wrapper, DDD rich domain model teaser (business methods over setters), Flyway V1 ↔ entity schema alignment | ✅ |
| **MT7** | [MT7_user_repository.md](MT7_user_repository.md) | Spring Data JPA interface-only pattern, dynamic proxy generation, `SimpleJpaRepository` backing impl, JpaRepository hierarchy, derived query methods (`findByEmail`, `existsByEmail`), `Optional` for null-safe lookups, `existsBy*` optimization (short-circuit SQL vs findBy.isPresent vs countBy), no `@Repository` needed, no `JpaSpecificationExecutor` (YAGNI for identity) | ✅ |
| **MT8** | [MT8_dtos_request_response.md](MT8_dtos_request_response.md) | CreateUserRequest + UserResponse records, `toString()` override on secrets-carrying records (default record toString leaks all fields — critical security concern for passwords), Jakarta Bean Validation (`@Email`, `@NotBlank`, `@Size`), BCrypt 72-byte truncation gotcha, `Role` enum + `boolean` primitive in response, no `passwordHash` in response, sub-package by direction | ✅ |
| **MT9** | [MT9_service_and_mapper.md](MT9_service_and_mapper.md) | Why BCrypt (slow by design, auto-salt, cost factor), PasswordEncoderConfig separate class, `PasswordEncoder` interface injection (DIP), UserService interface + impl pattern, `@Transactional` discipline even for single-write methods, UserMapper as `@Component` + 2-param `toEntity(request, hashedPassword)`, interface method `public` implicit (redundant) vs impl `public` mandatory (Java access-narrowing rule + LSP), race-condition awareness + DB UNIQUE as final defense, order matters: encode BEFORE save | ✅ |
| **MT10** | [MT10_user_controller.md](MT10_user_controller.md) | First API endpoint, `POST /api/v1/users/register` (domain ritual vs pure REST), 201 Created + Location header pattern (RFC 7231 + trade-off vs simpler), `ServletUriComponentsBuilder` context-aware URI (fromCurrentRequest vs fromCurrentContextPath — Location URL bug carry-forward), inject UserService interface (DIP), `@Valid @RequestBody` wiring, security auto-config 401 side effect (endpoint structurally correct, functional testing deferred to MT11) | ✅ (3 carry-forwards to MT11) |
| **MT11** | [MT11_security_config_minimal.md](MT11_security_config_minimal.md) | Minimal SecurityConfig, modern `SecurityFilterChain` bean pattern (not deprecated `WebSecurityConfigurerAdapter`), why disable 4 defaults (CSRF for REST, formLogin for API, httpBasic for JWT, sessions STATELESS for horizontal scale), URL authorization DSL + evaluation order (specific first, catch-all last), Location URL fix (`fromCurrentContextPath`), Phase 2 register flow FULLY functional end-to-end (201/409/400/403); carry-forward: `UserDetailsServiceAutoConfiguration` generated password log persists until MT12 | ✅ |
| **MT12** | [MT12_custom_user_details.md](MT12_custom_user_details.md) | Spring Security's `UserDetails` + `UserDetailsService` adapter pattern (entity-security decoupling), `"ROLE_"` prefix convention + silent-403 trap, email enumeration attack prevention via `UsernameNotFoundException` (OWASP A07:2021), `getUser()` custom exposure for MT18 profile endpoint, 3 non-expired booleans hardcoded (future hardening carry-forward), Spring Boot auto-config generated password log auto-disappears (`@ConditionalOnMissingBean(UserDetailsService.class)` goes false) | ✅ |
| **MT13** | [MT13_login_endpoint.md](MT13_login_endpoint.md) | Login flow via `AuthenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(...))`, exposing `AuthenticationManager` bean via `AuthenticationConfiguration.getAuthenticationManager()` (Spring Security 5.7+ removed auto-exposure), typed authentication exceptions hierarchy (BadCredentials/Disabled/Locked/Expired → MT17 handlers), `UsernameNotFoundException` masked as `BadCredentialsException` for enumeration prevention, placeholder accessToken (MT14 wires JwtService), `/api/v1/auth/**` permit pattern, 200 OK (not 201) for login semantic, `security/dto/` separation from `user/dto/` | ✅ |
| **MT14** | [MT14_jwt_service.md](MT14_jwt_service.md) | JWT structure (3-part base64: header/payload/signature), HS256/HS512 symmetric vs RS256 asymmetric trade-off (MT31 migration path), jjwt library (3 modular jars), `@ConfigurationProperties` + `@Validated` + record pattern for type-safe config, `@PostConstruct` for derived state (SecretKey from secret), `Keys.hmacShaKeyFor` + jjwt's auto-algorithm selection by key size, 5 minimal JWT claims (sub/iss/iat/exp/role) per industry best practice (not firstName/lastName — bloat/staleness/PII), `iss` claim importance for downstream issuer verification | ✅ |
| **MT15** | [MT15_jwt_filter_skeleton.md](MT15_jwt_filter_skeleton.md) | Servlet Filter 101 (vs HandlerInterceptor/AOP), `OncePerRequestFilter` for once-per-HTTP-request guarantee (not per dispatcher), NO `@Component` on filter to avoid Spring Boot's double auto-registration, hybrid DI pattern (Spring→SecurityConfig→manual→filter), `addFilterBefore(UsernamePasswordAuthenticationFilter.class)` convention, `SecurityErrorResponseWriter` for filter-level JSON error writing (ObjectMapper-injected, ErrorResponse shape parity with GlobalExceptionHandler, UTF-8 explicit), skeleton pattern (structure locks, MT16 fills branches) | ✅ |

---

## How to use

- Order mein padho — baad wale MTs build karte hain pehle wali pe
- Har note self-contained: concept + code + interview framings + pitfalls
- Interview framings end mein zaroor pado
- Catalog revision notes se reference karo jab pattern pehle encounter ho chuki ho

## Related

- `../MASTER_PLAN.md` — v2 rebuild plan + MT progress tracking
- Catalog revision notes (pattern reference): `~/Documents/Personal/ecommerce-microservice/identity-service/docs_product/claude/revision/`
- Original identity notes (English, for comparison): `../../../identity-service/docs/claude/notes/`
