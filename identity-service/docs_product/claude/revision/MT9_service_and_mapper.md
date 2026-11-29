# MT9 — Service Layer + Mapper

> **Covers:** product-service MT9 (`ProductService` interface + `ProductServiceImpl` + `ProductMapper`).
> **Concepts:** Interface/impl separation, constructor DI vs field injection, `@Transactional` (propagation, readOnly, placement), mapper pattern (bean vs static), business logic placement, race-condition awareness, record accessor methods vs Lombok getters.
> **Prerequisite:** MT5 (exceptions), MT6 (Entity), MT7 (Repository), MT8 (DTOs).
> **Follow-up:** MT10 (Controller will wire this service).

---

## Part A — Interface/Impl separation (trade-offs)

### Two valid approaches

| | Interface + Impl | Just Class |
|---|---|---|
| Code volume | More (2 files) | Less (1 file) |
| Testability | Easy mock (interface) | Mock works too (CGLIB) |
| Multi-implementations | Clean (`EmailService` → `SmtpEmailService`, `MockEmailService`) | Needs refactor |
| AOP proxy type | JDK dynamic (simpler) | CGLIB (bytecode) |
| Documentation | Interface = public contract | Harder to separate |
| Over-engineering | High for simple services | Low |

### Why we chose interface pattern here

1. **Identity-service consistency** — same pattern across services (`UserService` + `UserServiceImpl`)
2. **Interview expectation** — Indian SDE2 interviewers often ask "did you decouple with interface?"
3. **Testing/mocking** — alternate implementations for tests
4. **AOP proxy preference** — JDK dynamic proxy when interface exists (slightly cleaner than CGLIB)

Modern teams **drop interface for simple services** — both valid. Our choice is deliberate convention.

### Interview framing
> *"Service interface pattern historically enabled JDK dynamic proxies (faster than CGLIB) aur loose coupling for testing. Modern Spring mein CGLIB proxies classes pe seamlessly kaam karti, isliye 'interface for interface's sake' zaroori nahi. Hum catalog mein interface use karte hain two reasons se: (1) identity-service consistency; (2) future need for alternative implementations. Conscious decision, not blind convention."*

---

## Part B — Constructor DI over field injection (SDE2 filter)

### Anti-pattern

```java
@Service
public class ProductServiceImpl implements ProductService {
    @Autowired
    private ProductRepository repository;        // ← field injection
}
```

### Correct pattern

```java
@Service
@RequiredArgsConstructor                          // Lombok generates constructor
public class ProductServiceImpl implements ProductService {
    private final ProductRepository repository;   // final + constructor-injected
}
```

### Why constructor injection wins

| Aspect | Field (`@Autowired`) | Constructor |
|---|---|---|
| Immutability | Non-final (reflection sets) | `final` field — can't reassign |
| Circular dependency | Hidden, lazy-resolved | **Boot fail** — detected immediately |
| Testability | Needs Spring context/reflection | Plain `new X(mockDeps)` in unit tests |
| Required deps explicit | Hidden in field list | Constructor signature = contract |
| NullPointer risk | Possible if injection fails | Guaranteed set at construction |

### `@RequiredArgsConstructor`

Lombok generates constructor with **all `final` fields** as parameters. Saves boilerplate — manual constructor writing avoided.

### Interview framing
> *"Constructor injection industry standard hai Spring Boot 4.3+ se (official recommendation). Four advantages: (1) immutability via `final`, (2) fail-fast circular dependency detection at boot, (3) unit-testability without Spring context, (4) explicit contract via constructor signature. Field injection `@Autowired` only for backward-compatible legacy code. Lombok's `@RequiredArgsConstructor` boilerplate eliminate karta."*

---

## Part C — `@Transactional` — propagation, readOnly, placement

### What it does
Method ko transaction mein wrap karta. Start → commit (if success) ya rollback (on exception).

### Where to apply

**Service layer**, not repository, not controller.
- Service = business logic boundary — one logical unit of work
- Repository = single-entity CRUD — Spring Data already wraps standards
- Controller = HTTP concern — shouldn't know about DB transactions

### readOnly flag

```java
@Transactional(readOnly = true)     // queries
public Product getById(Long id) { ... }

@Transactional                      // mutations
public Product create(CreateProductRequest req) { ... }
```

`readOnly = true` tells Hibernate:
- Skip dirty-check on entity flush (performance)
- Hint to DB driver "this is read-only"
- Can route to read replica (future DB clustering)

### Two valid placement patterns

**Pattern A: Class-level readOnly=true + method overrides**
```java
@Service
@Transactional(readOnly = true)       // default for all methods
public class ProductServiceImpl {

    public Product getById(Long id) { ... }         // inherits readOnly=true

    @Transactional                                    // override for mutation
    public Product create(...) { ... }
}
```

**Pattern B: Per-method explicit** (our choice in catalog)
```java
@Service
public class ProductServiceImpl {

    @Transactional
    public Product create(...) { ... }

    @Transactional(readOnly = true)
    public Product getById(Long id) { ... }
}
```

Both valid. Pattern A cleaner for read-heavy services. Pattern B makes each method's transactional semantics locally obvious.

### Propagation (quick intro — full drill in D4)

```java
@Transactional(propagation = Propagation.REQUIRED)        // default — join existing or create new
@Transactional(propagation = Propagation.REQUIRES_NEW)    // always new, suspend parent
@Transactional(propagation = Propagation.NESTED)          // savepoint within parent
```

Catalog uses **default (REQUIRED)**. Advanced scenarios in Order service (D4 drill Jan 4-10).

### Common gotcha — self-invocation

```java
@Service
public class ProductServiceImpl {
    public void outer() {
        inner();   // ← @Transactional on inner() IGNORED (self-call bypasses proxy)
    }

    @Transactional
    public void inner() { ... }
}
```

Spring's `@Transactional` works via proxy. Self-invocation (`this.inner()`) skips proxy → no transaction. Full drill in D4 (Order Part 1).

---

## Part D — Mapper pattern

### Why mapper separate class

Entity ↔ DTO conversion in service method = clutter. Mapper encapsulates.

### Why `@Component` bean, not static utility

| | `@Component` bean | Static utility |
|---|---|---|
| Injection | Spring injects | Direct static call |
| Stateful | Can hold state, inject other deps | No state possible |
| Testable | Mockable | Hard to mock static |
| Composable | Can inject other mappers | Can't inject |

**Beans win** for growing complexity. Identity uses `@Component UserMapper`.

### Third-party alternatives (not for us)

- **MapStruct** — annotation processor, generates mapper code at compile time, zero runtime cost
- **ModelMapper** — reflection-based, runtime cost

Overkill for catalog MVP. Manual mapper = clear, debuggable.

### Entity accessor vs record accessor

```java
entity.getName()       // Lombok @Getter generates "get" prefix
record.name()          // Record accessor, NO "get" prefix
```

Mapper code mein dono styles coexist — gotcha for newcomers.

### Interview framing
> *"Mapper layer DTO-entity conversion ko service layer se decouple karta. Service business logic focused rehti, mapping boilerplate alag. Spring bean (`@Component`) over static utility — testability (mockable), composability (DI into mapper when nested DTOs aa jate), future AOP hooks. Large projects mein MapStruct compile-time mapper generation use karte — zero runtime reflection cost."*

---

## Part E — Business logic placement

### Where does duplicate-name check go?

- **Not in controller** — controllers HTTP-aware
- **Not in repository** — repositories data-access
- **In service** — business logic layer

```java
public ProductResponse create(CreateProductRequest req) {
    if (repository.existsByName(req.name())) {
        throw new ResourceAlreadyExistsException("Product with name '" + req.name() + "' already exists");
    }
    // ... save + return
}
```

### Race condition awareness (interview filter)

```java
if (repository.existsByName(req.name())) { throw ... }   // ← check
repository.save(entity);                                  // ← save
```

Between check and save, another thread can insert same name. Both pass check, both save → **unique constraint violation at DB**.

**Defense layers:**
1. **DB `uk_products_name` UNIQUE constraint** — final defense, catches concurrent duplicates
2. **Service existsBy check** — fast UX path (clean 409), not atomic
3. **Future enhancement** — catch `DataIntegrityViolationException` + re-throw `ResourceAlreadyExistsException` for consistent user response even in race

### Interview framing
> *"`existsByName` check service mein race-condition-prone — check aur save ke beech window hai. DB unique constraint final defense — concurrent duplicates DB-level fail honge. Production pattern: service check UX ke liye (409 Conflict with clear message), DB constraint safety net. `DataIntegrityViolationException` catch karke `ResourceAlreadyExistsException` throw karna polish — ugly 500 ko clean 409 mein convert. Pessimistic locking (`SELECT FOR UPDATE`) full-proof but performance cost — e-commerce catalog ke liye over-engineering, inventory service mein critical."*

---

## Part F — Final file contents

### `ProductService.java` (interface)

```java
package com.commerce.catalog.product;

import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;

public interface ProductService {
    ProductResponse create(CreateProductRequest request);
    ProductResponse getById(Long productId);
}
```

### `ProductMapper.java`

```java
package com.commerce.catalog.product;

import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import org.springframework.stereotype.Component;

@Component
public class ProductMapper {

    public ProductEntity toEntity(CreateProductRequest request) {
        return ProductEntity.builder()
                .name(request.name())
                .description(request.description())
                .price(request.price())
                .category(request.category())
                .build();
    }

    public ProductResponse toResponse(ProductEntity entity) {
        return new ProductResponse(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getPrice(),
                entity.getCategory(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
```

### `ProductServiceImpl.java`

```java
package com.commerce.catalog.product;

import com.commerce.catalog.common.exception.ResourceAlreadyExistsException;
import com.commerce.catalog.common.exception.ResourceNotFoundException;
import com.commerce.catalog.product.dto.request.CreateProductRequest;
import com.commerce.catalog.product.dto.response.ProductResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    @Override
    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        if (productRepository.existsByName(request.name())) {
            throw new ResourceAlreadyExistsException(
                    "Product with name : " + request.name() + " already present"
            );
        }
        ProductEntity product = productRepository.save(productMapper.toEntity(request));
        return productMapper.toResponse(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(Long productId) {
        ProductEntity product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product with id : " + productId + " not found"
                ));
        return productMapper.toResponse(product);
    }
}
```

---

## Quick revision checklist

- [ ] Interface + Impl separation — deliberate, not blind convention
- [ ] `@Service` on impl (business layer marker)
- [ ] `@RequiredArgsConstructor` + `final` fields = constructor injection via Lombok
- [ ] Constructor injection > field injection (immutability, testability, fail-fast circular dep detection)
- [ ] `@Transactional` on service methods (not repo, not controller)
- [ ] `readOnly = true` for queries (perf + replica routing hint)
- [ ] Two placement patterns: class-level default + method overrides, OR per-method explicit — both valid
- [ ] Default propagation is `REQUIRED`
- [ ] Self-invocation gotcha: `this.method()` bypasses `@Transactional` proxy
- [ ] Mapper as `@Component` (not static) — testable, composable, DI-friendly
- [ ] Record accessor: `.name()` (no get); Lombok getter: `.getName()` (prefix)
- [ ] Business logic in service (not controller, not repository)
- [ ] `existsBy*` + save has race condition; DB UNIQUE constraint is final defense
- [ ] Throw custom exceptions (`ResourceNotFoundException`, `ResourceAlreadyExistsException`) with descriptive messages
- [ ] Return DTOs from service (never entities)

---

## Source session

- Session date: 2026-11-28
- MT: product-service MT9 (service + mapper)
- Files built: `product-service/src/main/java/com/commerce/catalog/product/{ProductService, ProductServiceImpl, ProductMapper}.java`
- Related MASTER_PLAN entry: Phase 2, MT9 ✅
- Related revision notes: [MT5 common layer](MT5_common_layer.md), [MT6 ProductEntity](MT6_product_entity.md), [MT7 ProductRepository](MT7_product_repository.md), [MT8 DTOs](MT8_dtos_request_response.md)
