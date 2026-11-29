# Identity-v2 MT9 — UserService + UserMapper + BCrypt

> **Covers:** identity-v2 MT9 (UserService interface + impl, UserMapper, PasswordEncoderConfig).
> **Reference source:** `identity-service/src/main/java/com/commerce/identity/user/{UserService, UserServiceImpl, UserMapper}.java` + `config/PasswordEncoderConfig.java`.
> **Follow-up:** MT10 (UserController register endpoint).

---

## Why this MT exists

MT6-8 built: entity, repository, DTOs. Now business logic layer:
- Accept `CreateUserRequest`
- **Hash password with BCrypt** (plain password NEVER stored)
- Check duplicate email (business rule → 409 if exists)
- Persist via repository
- Return `UserResponse` (without hash)

**Dependency chain:** Entity (MT6) → Repository (MT7) → DTOs (MT8) → **Service + Mapper (MT9)** → Controller (MT10)

---

## Why BCrypt (not plain SHA-256, MD5)

### Problem with naive hashing
Hash functions designed for speed (SHA-256, MD5). GPU hashes billions/sec → brute force trivial. Rainbow tables precompute hash→password mappings for all common passwords.

### BCrypt advantages (since 1999)
- **Deliberately slow** — cost factor default 10 = `2^10 = 1024` internal iterations ~100ms per hash
- **Automatic per-hash salt** → rainbow tables useless
- **Adaptive** — bump cost as hardware gets faster
- Mature, massive deployment confidence

### BCrypt output format (60 chars)
```
$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy
│  │   │                                                    │
│  │   │                                                    └── hash (31 base64)
│  │   └── salt (22 base64 = 16 random bytes)
│  └── cost factor (10 = 2^10 iterations)
└── algorithm version
```

### BCrypt 72-byte truncation gotcha (recap MT8)
BCrypt accepts only first 72 bytes of input. Longer passwords silently truncate → two different passwords with same first 72 chars produce identical hash. DTO validation should cap at 72-100 chars.

### Modern alternatives
- **Argon2id** (2015 PHC winner) — memory-hard, GPU-resistant, no length limit
- **scrypt** (2009) — memory-hard
- **PBKDF2** — older, acceptable

### Interview framing
> *"Password hashing needs SLOW algorithms, not fast. Fast hashes (SHA-256, MD5) designed for data integrity — GPU brute force trivial. BCrypt deliberately slow via cost factor (default 10 = 1024 iterations, ~100ms/hash). Automatic salt eliminates rainbow tables. Spring Security's `BCryptPasswordEncoder` default. Modern alternatives: Argon2id (memory-hard, PHC-2015 winner) slowly replacing BCrypt in greenfield apps. SHA-256 for passwords = interview CV-destroyer."*

---

## `spring-boot-starter-security` dep

### What it brings
- `BCryptPasswordEncoder` class (via `spring-security-crypto` transitively)
- Spring Security infrastructure (needed for MT11+)
- **Auto-config: all endpoints locked** (401 by default, "Using generated security password" logged)

### Side effect for MT10 testing
Adding security starter + creating controller in MT10 → **endpoint returns 401** when curled. **This is EXPECTED** until MT11 SecurityConfig adds `permitAll` for registration.

### Why add now (MT9) not later (MT11)
- `BCryptPasswordEncoder` comes from `spring-security-crypto` (transitive dep of security starter)
- Could add standalone `spring-security-crypto` for just BCrypt, but we'd add full starter at MT11 anyway
- Original identity pattern: add at MT9 → brief 401 period MT10 → fixed MT11
- Pattern match

---

## PasswordEncoderConfig — why separate class

### Option A (inline on main class)
```java
@SpringBootApplication
public class IdentityServiceApplication {
    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    public static void main(...) { ... }
}
```
Short but pollutes main class (should be pure bootstrap).

### Option B (our choice — separate `config/PasswordEncoderConfig`)
```java
@Configuration
public class PasswordEncoderConfig {
    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
}
```

**Why:**
- Main class pure bootstrap
- Discoverability (`PasswordEncoderConfig` filename self-documents)
- Scales (more security beans later: JWT services, auth providers)
- Original identity pattern

### Why return type `PasswordEncoder` (interface), not `BCryptPasswordEncoder` (impl)

```java
@Bean
public PasswordEncoder passwordEncoder() {         // ← interface return type
    return new BCryptPasswordEncoder();
}
```

- Callers inject `PasswordEncoder` interface — depend on abstraction (Dependency Inversion Principle)
- Future upgrade: swap `BCryptPasswordEncoder` → `Argon2PasswordEncoder` — zero caller changes
- Interview nugget: Spring Security's `PasswordEncoder` interface + `BCrypt`/`Argon2`/`Pbkdf2` impls — choice pattern lets you upgrade hashing algorithm via bean swap

### Why default cost (no `BCryptPasswordEncoder(cost)` param)
Default cost 10 = `2^10 = 1024` iterations = ~100ms per hash on modern CPU. Sensible balance:
- Too fast (cost 4-5) → brute force feasible
- Too slow (cost 15+) → poor UX on login, DoS vector

Adjustable to `BCryptPasswordEncoder(12)` if security policy demands.

---

## UserService interface + impl

### Why interface + impl separation (recap)

Trade-off valid either way; follow original identity convention (interface present).

- **Pro:** decouples contract, mockability, future swap
- **Con:** extra file

### Why MT9 only has `register()` method

Original identity's `UserService` has 3 methods:
- `register()` — MT9 scope
- `me(CustomUserDetails)` — needs security context, MT18
- `approveUser(Long)` — needs admin endpoint, MT18

**MT9 starts minimal.** Other methods added in future MTs when their dependencies are ready.

### Final UserService interface
```java
public interface UserService {
    UserResponse register(CreateUserRequest request);
}
```

**Note:** `public` keyword on method OMITTED — interface abstract methods are implicitly `public abstract`. Redundant to write.

### Interview nugget: interface vs impl `public` asymmetry

| | Interface abstract method | Impl class method overriding it |
|---|---|---|
| `public` keyword | Implicit (always public, keyword optional) | **Mandatory** — Java access-narrowing rule prevents omitting |
| Compile if `public` removed | ✅ (bytecode identical) | ❌ Compile error "package-private weaker than public" |

**Liskov Substitution Principle enforcement:** impl can't narrow interface's access — would break polymorphic calls.

---

## UserServiceImpl

```java
@Service
@RequiredArgsConstructor
@Transactional
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public UserResponse register(CreateUserRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ResourceAlreadyExistsException(
                "User with email : " + request.email() + " already exists !"
            );
        }

        String hashedPassword = passwordEncoder.encode(request.password());
        UserEntity user = userMapper.toEntity(request, hashedPassword);
        UserEntity savedUser = userRepository.save(user);

        return userMapper.toResponse(savedUser);
    }
}
```

### Line-by-line "why"

- **`@Service`** — business layer stereotype (specialized `@Component`)
- **`@RequiredArgsConstructor`** — Lombok generates constructor for `final` fields → constructor injection pattern (no `@Autowired` on fields)
- **`@Transactional` (class-level)** — all methods wrapped in transaction. `register()` is a mutation → write transaction. Consistent discipline: even single-write methods benefit from transactional boundary (future evolution: publish event + save = 2 writes, needs atomicity)
- **`private final`** on all 3 deps — immutable, fail-fast on construction, testable
- **`PasswordEncoder` (interface) injected** — not `BCryptPasswordEncoder` concrete; Dependency Inversion Principle
- **`existsByEmail` check first** — business rule enforcement before expensive operations
- **`ResourceAlreadyExistsException` throw** → GlobalExceptionHandler (MT5) → 409 Conflict response
- **`passwordEncoder.encode(request.password())` BEFORE save** — critical order; plain password never hits DB
- **`userMapper.toEntity(request, hashedPassword)`** — mapper combines request + hashedPassword into entity
- **`userRepository.save(user)`** — INSERT (entity has `id=null` → transient → persist)
- **`userMapper.toResponse(savedUser)`** — safe DTO return; no passwordHash exposed

### Why `@Transactional` matters even for single-write methods

For `register()` with ONE save:
- Without `@Transactional`: Spring auto-commits each SQL individually. Single write = functionally OK.
- With `@Transactional`: method boundary wraps DB call atomically.

**Why always use:**
- **Defensive consistency** — future enhancement (publish event + save = 2 writes) assumes transactional boundary exists
- **Rollback on exception** — if any part fails, entire operation undone
- **Lazy-loading support** — Hibernate session active throughout method
- **OSIV disabled** (per MT2 config) — `@Transactional` provides the session boundary

Adding later = retrofit across all services. Add from day 1.

### Race condition awareness

```java
if (repository.existsByEmail(email)) { throw ... }    // ← check
repository.save(entity);                               // ← save
```

Window between check and save → concurrent registration same email possible.

**DB `uk_users_email` UNIQUE constraint = final defense.** Second INSERT fails with `DataIntegrityViolationException` → safety net catches → 500 fallback (ugly but DB integrity preserved).

**Production hardening:** catch `DataIntegrityViolationException` in service, re-throw `ResourceAlreadyExistsException` for clean 409 instead of 500 fallback.

---

## UserMapper

```java
@Component
public class UserMapper {

    public UserEntity toEntity(CreateUserRequest request, String hashedPassword) {
        return UserEntity.builder()
            .email(request.email())
            .passwordHash(hashedPassword)
            .firstName(request.firstName())
            .lastName(request.lastName())
            .role(Role.USER)
            .enabled(false)
            .build();
    }

    public UserResponse toResponse(UserEntity entity) {
        return new UserResponse(
            entity.getId(),
            entity.getEmail(),
            entity.getFirstName(),
            entity.getLastName(),
            entity.getRole(),
            entity.isEnabled(),
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
```

### Why `@Component` (not static utility)

| | `@Component` bean | Static utility |
|---|---|---|
| Injection | Spring injects | Direct static call |
| Stateful | Can hold state, inject other deps | No state possible |
| Testable | Mockable | Hard to mock static |
| Composable | Can inject other mappers | Can't inject |

**Beans win** for growing complexity. Original identity uses `@Component`.

### Why `toEntity` takes 2 params (request + hashedPassword)

```java
public UserEntity toEntity(CreateUserRequest request, String hashedPassword) { ... }
                            ↑                         ↑
                            raw (contains plain pw)   hashed
```

**Separation of concerns:**
- Request DTO has `password` (plain)
- Entity has `passwordHash` (hashed)
- Mapper = structure converter; combines raw + hashed into entity
- Service = orchestrator; knows business rules, calls PasswordEncoder, passes both to mapper
- DTOs immutable → can't "swap" password field in-place

### Why defaults `Role.USER` + `enabled(false)` in mapper

- **`Role.USER`** — new registrations always USER (admin assignment via separate endpoint, future)
- **`enabled(false)`** — admin-approval pattern (MT4 schema `DEFAULT FALSE`)
- Matches entity invariants + Flyway schema

### Why `entity.isEnabled()` (not `getEnabled()`)

Lombok `@Getter` generates different getter names based on field type:
- `boolean enabled` → `isEnabled()` (primitive, `is` prefix)
- `Boolean enabled` → `getEnabled()` (wrapper, `get` prefix)

Java Bean convention — primitive booleans use `is` prefix semantically "is this?"

### Why record canonical constructor for `UserResponse`

```java
return new UserResponse(entity.getId(), entity.getEmail(), ...);
```

Records have all-args canonical constructor built-in. Direct use clean + efficient.

---

## Done criteria (met)

- [x] `pom.xml` has `spring-boot-starter-security`
- [x] `config/PasswordEncoderConfig.java` with `@Bean PasswordEncoder`
- [x] `user/UserService.java` interface with `register(CreateUserRequest)`
- [x] `user/UserServiceImpl.java` with `@Service` + `@RequiredArgsConstructor` + `@Transactional` + constructor injection
- [x] `user/UserMapper.java` with `@Component` + `toEntity(request, hashedPassword)` + `toResponse(entity)`
- [x] `./mvnw test` → passes
- [x] `Using generated security password: ...` log present (expected security starter side effect)

---

## Common pitfalls (interview + personal)

### Pitfall 1: Field injection `@Autowired`
```java
@Autowired private UserRepository repo;     // ❌ anti-pattern
```
Constructor injection better: immutable, testable, fail-fast circular dep detection. `@RequiredArgsConstructor` on `final` fields is cleanest.

### Pitfall 2: Missing `@Transactional`
Service methods without `@Transactional` auto-commit per SQL. Fine for single-write today; breaks on future multi-write evolution. Add from day 1.

### Pitfall 3: Injecting `BCryptPasswordEncoder` concrete
```java
private final BCryptPasswordEncoder encoder;     // ❌ depend on impl
```
Breaks Dependency Inversion. Inject `PasswordEncoder` interface → future algorithm swap trivial.

### Pitfall 4: Static mapper methods
```java
public static UserEntity toEntity(...) { ... }   // ❌ not injectable
```
Can't mock in tests, can't compose with other beans. `@Component` bean always.

### Pitfall 5: Calling `save()` before `encode()`
```java
userRepository.save(entity);               // ❌ plain password in entity
String hash = passwordEncoder.encode(...);
```
Catastrophic — plain password persisted. **Always encode first, then save.**

### Pitfall 6: Passing plain `request.password()` to mapper
```java
.passwordHash(request.password())    // ❌ plain password stored as "hash"
```
Mapper stores whatever you pass. Service MUST pass hashed value.

### Pitfall 7: `getEnabled()` instead of `isEnabled()` for primitive boolean
Lombok generates `is` prefix for primitive boolean. `getEnabled()` would be for `Boolean` wrapper → compile error if field is primitive.

### Pitfall 8: Interface method with redundant `public` keyword
Technically legal, functionally identical. Modern style guides omit (JDK's own interfaces don't write `public`).

### Pitfall 9: Impl class method WITHOUT `public`
Java access-narrowing rule — impl can't narrow interface's implicit `public` to package-private. Compile error.

---

## Source session

- Session date: 2026-11-29
- MT: identity-service-v2 MT9 (service + mapper + BCrypt)
- Files built: `src/main/java/com/commerce/identity/config/PasswordEncoderConfig.java`, `src/main/java/com/commerce/identity/user/{UserService, UserServiceImpl, UserMapper}.java`, `pom.xml` (security starter)
- Related MASTER_PLAN entry: Phase 2, MT9 ✅
- Reference: original identity `user/` + `config/PasswordEncoderConfig.java`
