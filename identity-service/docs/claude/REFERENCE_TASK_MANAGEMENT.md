---
name: task-management reference project
description: User's own prior Spring Boot project at ~/Documents/Personal/task-management.zip. Use its structure and patterns as the style template when mentoring on identity-service.
type: reference
originSessionId: 35de6032-fd63-40f7-a218-a2d6f1ee7c8e
---
**Location:** `/Users/ashishsrivastava/Documents/Personal/task-management.zip` (extracted to `/tmp/tm-ref/task-management/` during 2026-10-19 session; re-extract if needed).

**What it is:** User's prior Spring Boot monolith (`com.api_task_management`, modules: `auth/`, `user/`, `project/`, `task/`, `comment/`, `permission/`, `security/`, `common/`). It's their mental template — mirror its structure and idioms when coaching on identity-service.

**Style patterns to mirror:**
- Package-by-feature with `{feature}/{controller,service,repository,entity,dto,constant}`; `common/` for cross-cutting.
- `interface Xxx` + `XxxImpl` for services; constructor DI via Lombok `@RequiredArgsConstructor`.
- Inline `toResponse(entity)` mapper inside the Service Impl (no MapStruct).
- `GlobalExceptionHandler` with `BusinessException` → 400, `ResourceNotFoundException` → 404, `ResourceAlreadyExistsException` → 409, `AuthorizationDeniedException` → 403, generic `Exception` → 500.
- `ErrorResponse(timestamp, status, error, message, path, fieldErrors)` — Spring Boot-style error body.
- Spring Security: `SecurityConfig` with CSRF/formLogin/httpBasic disabled, stateless sessions, `@EnableMethodSecurity`, `@PreAuthorize("hasRole('ADMIN')")` on sensitive service methods.
- JWT filter is **branch-rich**: separate messages for Empty Bearer, Unsupported scheme, Token Expired, Invalid Token, Invalid JWT subject, User not found, account-disabled, subject mismatch. Each branch calls a shared `writeUnauthorized(request, response, message)` helper.
- Shared `SecurityErrorResponseWriter` writes the error JSON; used by filter, entry point, and access-denied handler.
- `CustomAuthenticationEntryPoint` → 401 "Token Missing"; `CustomAccessDeniedHandler` → 403.
- Flyway migrations: `V1__…`, `V2__…`.
- Pagination: `PageResponse<T>` wrapper + `Pageable` + sort-field whitelist constant (`UserSortFields.ALLOWED_FIELDS`) to prevent sort-injection.
- Dynamic filtering: `UserSpecification` / `ProjectSpecification` via `Specification<T>`.
- Tests: JUnit 5 + Mockito; `@ExtendWith(MockitoExtension.class)` + `@Mock` + `@InjectMocks`.
- Learning notes left as inline comments — this is intentional and useful for interview review.

**Known choices in reference (not necessarily SDE2-ideal — flag when teaching):**
- `JwtAuthenticationFilter` has BOTH `@Component` AND is wired via `addFilterBefore(...)`. This double-registers in the servlet chain AND Spring Security chain. Teach the correct fix: drop `@Component`, keep `addFilterBefore`.
- Account-status checks live in both `AuthServiceImpl.login` (pre-authenticate) and the JWT filter (per-request). The reference has long comments explaining this split.
- `SecurityConfig` also contains the `PasswordEncoder` bean (not extracted). In identity-service, the user has `PasswordConfig` separated — that's actually cleaner.

**Jackson 3 note (correction to earlier review):** The import `tools.jackson.databind.ObjectMapper` is the Jackson 3.x package namespace, not a typo. Spring Boot 4.x pulls in Jackson 3, which lives under `tools.jackson.*`. My earlier flag that it was "wrong package" was mistaken — do not repeat it. (Jackson 2's `com.fasterxml.jackson.*` still coexists during the migration window.)
