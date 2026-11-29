# MT9 — `UserService` + `UserMapper` + BCrypt

## One-line summary
Registration flow in three layers: interface + `@Service @Transactional` impl + mapper. BCrypt via Spring Security's `PasswordEncoder` bean. Constructor injection, final deps, duplicate-email check before hashing.

---

## The flow

```
POST /api/v1/users
    ↓
UserController.register(request)
    ↓
UserService.register(request)       ← this layer
    1. existsByEmail(email)        → if yes: throw ResourceAlreadyExistsException (409)
    2. passwordEncoder.encode(raw) → bcrypt hash
    3. mapper.toEntity(req, hash)  → UserEntity with role=USER, enabled=false
    4. repo.save(entity)
    5. mapper.toResponse(saved)    → UserResponse (no password)
    ↓
Controller returns 201
```

---

## Interface + Impl pattern

```java
public interface UserService {
    UserResponse register(CreateUserRequest request);
}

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
                "Email already registered: " + request.email());
        }
        String hashed = passwordEncoder.encode(request.password());
        UserEntity entity = userMapper.toEntity(request, hashed);
        UserEntity saved = userRepository.save(entity);
        return userMapper.toResponse(saved);
    }
}
```

### Why interface + Impl

| Benefit | Reason |
|---|---|
| Decoupling | Controllers depend on `UserService`, swap impls freely |
| Testing | Mock the interface in controller tests |
| AOP proxies | Spring uses JDK dynamic proxy with interface (cleaner than CGLIB without) |
| Documentation | Interface = public contract; impl grows helpers freely |

---

## `@Transactional` — SDE2 depth

**Class-level `@Transactional`** = every public method runs in a DB transaction.

Defaults:
- `Propagation.REQUIRED` — reuse existing tx or start a new one.
- `Isolation.DEFAULT` — MySQL's default (`REPEATABLE_READ` for InnoDB).
- `readOnly = false` — writes allowed.
- `rollbackFor = RuntimeException.class` — rolls back on unchecked (why we use `RuntimeException` subtypes for domain errors).

**For read-only methods, annotate explicitly:**
```java
@Transactional(readOnly = true)
public UserResponse getById(Long id) { ... }
```

Benefits of `readOnly = true`:
- Hibernate skips dirty-check → performance.
- Some setups route readOnly to read replicas.
- Documents intent.

### Self-invocation trap (classic interview Q)

```java
public void methodA() {
    methodB();      // ← NOT transactional!
}

@Transactional
public void methodB() { ... }
```

`@Transactional` works via proxy. `this.methodB()` bypasses the proxy. Call `userService.methodB()` from another bean, or extract to a separate service.

---

## Why class-level `@Transactional` (not method-level only)

**Failure mode asymmetry:**
- Class-level + forget to mark a read as `readOnly` → read is write-capable (slightly slower, but **correct**).
- Method-level + forget `@Transactional` on a write → no tx at all, auto-commit per repo call, **silent correctness bug.**

Writes are the norm; reads are the exception → default should be write-capable → class-level.

**Even with class-level, mark reads `@Transactional(readOnly = true)` explicitly.** Performance + routing + documentation.

---

## BCrypt via Spring's `PasswordEncoder` bean

Separate `@Configuration`:
```java
@Configuration
public class PasswordEncoderConfig {
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();   // default strength 10
    }
}
```

### Why the `PasswordEncoder` interface?

```java
public interface PasswordEncoder {
    String encode(CharSequence rawPassword);
    boolean matches(CharSequence rawPassword, String encodedPassword);
}
```

- Decouples your service from the hashing algo.
- Spring Security's auth flow uses this same bean.
- Swap to Argon2/PBKDF2/scrypt by changing one bean.

### BCrypt specifics

- Default strength 10 = 2^10 iterations.
- Each hash is salted automatically → same password → different outputs.
- Encoded: `$2a$10$...` ~60 chars. Our `password_hash VARCHAR(255)` has massive headroom.
- **Never roll your own salting.**

---

## Constructor injection — only kind to use

```java
@Service
@RequiredArgsConstructor         // Lombok generates ctor for final fields
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
}
```

**Not field injection (`@Autowired` field) — ever.** Reasons:
- Fields can't be `final`.
- Dependencies hidden from constructor signature.
- Can't test without Spring.

**Not setter injection** — services aren't optional-dep targets.

---

## Why check duplicate BEFORE hashing

BCrypt takes ~100ms (deliberately slow). If email exists, we're rejecting anyway → don't waste 100ms hashing.

**TOCTOU race (interview-level):**
Between `existsByEmail` and `save`, another request could insert the same email. Our safety net = `UNIQUE` constraint on `email` column → `DataIntegrityViolationException` → 500 for one of two colliding requests. Acceptable for registration. Industrial fix = add a handler for `DataIntegrityViolationException` → 409.

---

## `UserMapper` — bean, not static

```java
@Component
public class UserMapper {
    public UserEntity toEntity(CreateUserRequest request, String passwordHash) {
        return UserEntity.builder()
            .email(request.email())
            .passwordHash(passwordHash)
            .firstName(request.firstName())
            .lastName(request.lastName())
            .role(Role.USER)         // default self-registration
            .enabled(false)          // admin approves (MT18)
            .build();
    }

    public UserResponse toResponse(UserEntity entity) {
        return new UserResponse(
            entity.getId(), entity.getEmail(),
            entity.getFirstName(), entity.getLastName(),
            entity.getRole(), entity.isEnabled(),
            entity.getCreatedAt(), entity.getUpdatedAt()
        );
    }
}
```

### Why `@Component` and not static?

Testability: mock it in service tests. Also just pedagogically shows DI patterns. For pure functions static is also fine; MapStruct is the production answer when you have many entity-DTO pairs.

---

## Interview Q&A

**Q: Why interface + Impl for services?**
**A:** Four reasons. (1) Decoupling — controllers depend on the interface, implementations can swap. (2) Testing — mocking the interface is clean. (3) Spring's JDK dynamic proxy works with interfaces for AOP (`@Transactional`) — cleaner than CGLIB. (4) Documentation — interface = contract; impl grows private helpers freely.

**Q: Why class-level `@Transactional`?**
**A:** The failure mode of forgetting method-level `@Transactional` on a write is a silent correctness bug — no transaction at all. The failure mode of forgetting `readOnly=true` on a read is a slight performance miss but still correct. Writes are the norm; reads are the exception. Default class-level write-capable, override reads to `readOnly=true` explicitly.

**Q: Why BCrypt specifically?**
**A:** Standard, salted automatically, deliberately slow (defends against brute-force), battle-tested. Spring's `PasswordEncoder` abstraction lets me swap to Argon2 or scrypt later by changing one bean — the services don't change.

**Q: What's the self-invocation trap with `@Transactional`?**
**A:** `@Transactional` works via a proxy. `this.someMethod()` bypasses the proxy. If method A inside a service calls method B of the same service via `this`, B doesn't get its transaction. Fix: call via the injected bean reference, or extract B to a separate service.

---

## Gotchas
- Missing `@Transactional` → each repo call is its own tx; no coordinated rollback.
- Field injection → can't be final, can't test without Spring.
- Forgot `@Service` → UserServiceImpl isn't a bean, injection fails at boot.
- Returning `UserEntity` from the service → leaks `passwordHash` to the controller layer. Always map to DTO.
