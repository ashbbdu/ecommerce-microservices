# MT7 — ProductRepository (Spring Data JPA)

> **Covers:** product-service MT7 (JpaRepository interface, query derivation, Specifications setup).
> **Concepts:** Spring Data JPA repository pattern, dynamic proxy generation, SimpleJpaRepository backing impl, JpaRepository hierarchy, query method derivation, `existsBy*` optimization, `JpaSpecificationExecutor`, EntityManager under the hood.
> **Prerequisite:** MT6 (ProductEntity).
> **Follow-up:** MT8 (DTOs), MT9 (Service), MT17-18 (pagination + specifications).

---

## Part A — Problem: hand-written DAO verbose

Traditional JDBC/JPA DAO code mein 30+ lines of CRUD boilerplate per entity. Error-prone, repetitive.

**Spring Data JPA ki magic:** interface likhne pe implementation runtime pe generate ho jaati.

```java
public interface ProductRepository extends JpaRepository<ProductEntity, Long> { }
```

**That's it.** Zero implementation. Full CRUD methods available via proxy injection.

---

## Part B — Repository interface hierarchy

```
Repository<T, ID>                      ← marker (empty interface)
    ↓ extends
CrudRepository<T, ID>                  ← save, findById, findAll, deleteById, count, existsById
    ↓ extends
PagingAndSortingRepository<T, ID>      ← findAll(Sort), findAll(Pageable)
    ↓ extends
JpaRepository<T, ID>                   ← flush, saveAndFlush, deleteAllInBatch, getReferenceById
```

### `JpaRepository` = sweet spot for JPA apps

- All CRUD operations
- Pagination + sorting support (critical for MT17)
- JPA-specific optimizations (flush control, batch deletes)

### Methods inherited for free

```java
// From CrudRepository
<S extends T> S save(S entity);              // INSERT or UPDATE
<S extends T> Iterable<S> saveAll(Iterable<S>);
Optional<T> findById(ID id);
boolean existsById(ID id);
Iterable<T> findAll();
long count();
void deleteById(ID id);
void delete(T entity);

// From PagingAndSortingRepository
Iterable<T> findAll(Sort sort);
Page<T> findAll(Pageable pageable);          // MT17 crucial

// From JpaRepository
List<T> findAll();                            // override returns List not Iterable
void flush();                                 // force immediate DB sync
<S extends T> S saveAndFlush(S entity);
void deleteAllInBatch();
T getReferenceById(ID id);                   // lazy proxy — avoid full fetch
```

---

## Part C — "Interface, not class" — how does it work?

### Common confusion
"Interface hai, methods implement nahi kiye — kaise chalta hai?"

### Answer: Spring Data generates proxy at runtime

Boot time pe Spring Data:
1. `@EnableJpaRepositories` auto-enables (Spring Boot auto-config)
2. Classpath scan `JpaRepository` sub-interfaces
3. Har interface ke liye **CGLIB/JDK dynamic proxy generate**
4. Proxy class saari methods implement karti via `SimpleJpaRepository` backing
5. Proxy ko bean bana ke context mein register

### Full call chain

```
Your code:
    productRepository.save(product)
           ↓
Proxy class (dynamically generated):
    ProductRepository$$EnhancerBySpringCGLIB_xxxx.save(product)
           ↓ delegates to
SimpleJpaRepository<ProductEntity, Long>.save(product)
           ↓ uses
EntityManager.persist(product)       ← JPA standard API
           ↓
Hibernate SessionImpl.persist()      ← JPA provider
           ↓
SQL executor → JDBC Connection → MySQL
```

### `SimpleJpaRepository` — the actual implementation

Full class name: `org.springframework.data.jpa.repository.support.SimpleJpaRepository`

```java
public class SimpleJpaRepository<T, ID> implements JpaRepositoryImplementation<T, ID> {

    private final JpaEntityInformation<T, ?> entityInformation;
    private final EntityManager entityManager;              // ← JPA's EntityManager
    private final PersistenceProvider provider;

    public SimpleJpaRepository(JpaEntityInformation<T, ?> entityInformation,
                               EntityManager entityManager) {    // ← constructor injection
        this.entityInformation = entityInformation;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<T> findById(ID id) {
        return Optional.ofNullable(entityManager.find(getDomainClass(), id));
    }

    @Override
    @Transactional
    public <S extends T> S save(S entity) {
        if (entityInformation.isNew(entity)) {
            entityManager.persist(entity);
            return entity;
        } else {
            return entityManager.merge(entity);
        }
    }
    // ... ~40 more methods
}
```

**Yeh real EntityManager calls karti hai hood ke neeche.** Tumhari "repository magic" ka asli kaam yahaan hota.

### Interview framing
> *"Spring Data JPA ka 'interface-only repository' pattern dynamic proxy generation pe depend karta. Boot time pe Spring Data `@EnableJpaRepositories` ke through classpath scan karta hai, aur CGLIB/JDK dynamic proxy classes generate karta runtime pe jo saari methods `SimpleJpaRepository` backing implementation ko delegate karti hain. `SimpleJpaRepository` khud JPA's `EntityManager` use karta underlying operations ke liye — `em.find()`, `em.persist()`, `em.merge()`. User sirf declarations likhta hai, framework code likhta — 'convention over configuration' at its peak."*

---

## Part D — Query derivation: method name → SQL

Spring Data ka asli magic — **method name se auto-generate query**.

### Pattern
```
<verb>By<Field><Operator>
```

Verbs: `find`, `exists`, `count`, `delete`

### Operator keywords (common)

| Keyword | SQL | Example |
|---|---|---|
| (none) | `=` | `findByName(String)` |
| `GreaterThan` / `LessThan` | `>` / `<` | `findByPriceGreaterThan` |
| `GreaterThanEqual` / `LessThanEqual` | `>=` / `<=` | — |
| `Between` | `BETWEEN` | `findByPriceBetween(min, max)` |
| `Like` / `NotLike` | `LIKE` | `findByNameLike("%phone%")` |
| `Containing` | `LIKE %x%` | `findByNameContaining("phone")` |
| `StartingWith` / `EndingWith` | `LIKE x%` / `LIKE %x` | — |
| `IgnoreCase` | `LOWER()` | `findByNameIgnoreCase` |
| `In` | `IN (?)` | `findByCategoryIn(List<String>)` |
| `IsNull` / `IsNotNull` | `IS NULL` | — |
| `True` / `False` | boolean | `findByActiveTrue` |
| `OrderBy<Field>Asc/Desc` | ORDER BY | `findByCategoryOrderByPriceAsc` |

### Examples

```java
Optional<ProductEntity> findByName(String name);
List<ProductEntity> findByCategory(String category);
List<ProductEntity> findByCategoryIgnoreCase(String category);
List<ProductEntity> findByPriceGreaterThan(BigDecimal min);
List<ProductEntity> findByPriceBetween(BigDecimal min, BigDecimal max);
long countByCategory(String category);
boolean existsByName(String name);
long deleteByCategory(String category);
List<ProductEntity> findByCategoryAndPriceLessThan(String cat, BigDecimal max);
Page<ProductEntity> findByCategory(String category, Pageable pageable);
```

### Compile-time-adjacent validation

Spring Data **validates method names boot time pe**:
- Parse method name → match entity fields
- Field not found → **boot fail** with clear error

```java
findByNaem(String name)     // typo
// Boot error: Property "naem" not found on type ProductEntity
```

Typos never ship — caught before serving traffic.

### Interview framing
> *"Spring Data's query derivation entity metadata + method name parsing ka combination hai. Parser `find/exists/count/delete` + `By` + field names + operator keywords recognize karta hai, JPQL generate karta boot time pe. Advantages: zero boilerplate, boot-time validation (before serving traffic), refactor-friendly (field rename → Spring Data enforces method rename). Downside: complex queries (joins, aggregates) ke liye `@Query` annotation chahiye — derivation sirf simple `WHERE` clauses handle karti hai."*

---

## Part E — `existsBy*` optimization (why we chose it)

MT7 mein humne `existsByName` chosen for duplicate check in MT9.

### Why not `findBy*.isPresent()`?

```java
// Workaround — inefficient
Optional<ProductEntity> existing = productRepository.findByName(req.name());
if (existing.isPresent()) { ... }
```

Fetches **full entity** — all columns, hydrates ORM object. Wastes network + memory when you only need "yes/no."

### Why not `countBy*() > 0`?

```java
// Workaround — also inefficient
long count = productRepository.countByName(req.name());
if (count > 0) { ... }
```

Counts **all matches** — scans every matching row even though we only need first.

### `existsBy*` — optimal

Spring Data generates (dialect-dependent):
```sql
SELECT 1 FROM products WHERE name = ? LIMIT 1
-- or
SELECT EXISTS(SELECT 1 FROM products WHERE name = ?)
```

**Short-circuits** at first match. Index-backed if column indexed. O(1) for indexed columns.

### Interview framing
> *"Duplicate checks ke liye `existsBy<Field>` hamesha prefer karo `findBy<Field>.isPresent()` over — short-circuit SQL generate hoti jo first match pe stop karti. `countBy<Field> > 0` bhi suboptimal — full scan karta count ke liye. `existsBy*` cost O(1) index lookup equivalent hai agar column indexed hai (humari `name` column pe `uk_products_name` UNIQUE constraint hai, which creates an implicit index)."*

---

## Part F — `@Query` for custom JPQL (when derivation isn't enough)

```java
@Query("SELECT p FROM ProductEntity p WHERE p.price < :maxPrice AND p.category IN :categories")
List<ProductEntity> findBudgetProductsIn(@Param("maxPrice") BigDecimal max, @Param("categories") List<String> cats);
```

### Use cases
- Multi-entity JOINs
- Aggregations (`GROUP BY`, `SUM`, `AVG`, `COUNT` with conditions)
- Native SQL: `@Query(value = "...", nativeQuery = true)` for DB-specific features
- Query logic beyond simple WHERE chains

### For catalog
MT7 mein hum simple derivation use kar rahe, `@Query` nahi. Later services (Order with joins) mein zaroorat padegi.

---

## Part G — `JpaSpecificationExecutor<T>` — dynamic filtering (MT18 prep)

```java
public interface ProductRepository extends
    JpaRepository<ProductEntity, Long>,
    JpaSpecificationExecutor<ProductEntity> {
}
```

### What it adds

```java
List<ProductEntity> findAll(Specification<ProductEntity> spec);
Page<ProductEntity> findAll(Specification<ProductEntity> spec, Pageable pageable);
long count(Specification<ProductEntity> spec);
Optional<ProductEntity> findOne(Specification<ProductEntity> spec);
```

### Use case: runtime-dynamic filters

```
GET /products?category=electronics&minPrice=1000&maxPrice=50000&nameContains=phone
```

User can combine any number of optional filters. Static method derivation isko handle nahi kar sakta (would need 2^N method variants). Specifications runtime pe compose karti SQL.

MT18 mein full deep dive. **Abhi sirf interface extend kar lo for future readiness.**

---

## Part H — `@Repository` annotation — needed?

**Technically NO** for JpaRepository sub-interfaces.

- Spring Data **automatically detects** them via `@EnableJpaRepositories`
- Exception translation (JDBC → Spring's `DataAccessException`) **also automatic** via proxy
- `@Repository` is for traditional `@Component`-style DAOs — not Spring Data interfaces

**Our convention:** don't add `@Repository` on JpaRepository interfaces. Not needed, not idiomatic. Identity-service bhi same pattern follow karti.

---

## Part I — Final file content

```java
package com.commerce.catalog.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductRepository extends
        JpaRepository<ProductEntity, Long>,
        JpaSpecificationExecutor<ProductEntity> {

    boolean existsByName(String name);
}
```

### Line-by-line "why"

- `package com.commerce.catalog.product;` — feature slice (same as entity)
- `JpaRepository<ProductEntity, Long>` — two type params: entity type + ID type (`Long`, matches BaseEntity.id)
- `JpaSpecificationExecutor<ProductEntity>` — enables Specifications for MT18 (same entity type)
- `boolean existsByName(String name)` — Spring Data derives optimal EXISTS query
- **No `@Repository`** annotation (redundant for JpaRepository)
- **No implementation** — Spring Data generates proxy
- **`public` keyword on method is implicit** (interface methods always public) — can omit

---

## Quick revision checklist

- [ ] Interface, not class
- [ ] `JpaRepository<EntityType, IDType>` extend — two generic params
- [ ] ID type matches `BaseEntity.id` type (Long)
- [ ] `JpaSpecificationExecutor<EntityType>` for dynamic filtering (MT18 ready)
- [ ] NO `@Repository` annotation (redundant)
- [ ] Spring Data generates proxy at runtime; `SimpleJpaRepository` is backing impl
- [ ] `SimpleJpaRepository` uses JPA `EntityManager` internally
- [ ] Method derivation: `find/exists/count/deleteBy<Field><Operator>`
- [ ] Boot-time name validation — typos fail fast
- [ ] `existsBy*` optimal for duplicate checks (short-circuit SELECT LIMIT 1)
- [ ] `@Query` for complex JPQL beyond derivation (joins, aggregates, native SQL)
- [ ] All interface methods implicitly `public`

---

## Source session

- Session date: 2026-11-28
- MT: product-service MT7 (ProductRepository)
- Files built: `product-service/src/main/java/com/commerce/catalog/product/ProductRepository.java`
- Related MASTER_PLAN entry: Phase 2, MT7 ✅
- Related revision notes: [MT6 ProductEntity](MT6_product_entity.md); [MT5 common layer](MT5_common_layer.md)
