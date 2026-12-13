# MT-P3 — Spring Data JPA Advanced

> **Status:** 🚧 IN PROGRESS. Sub-steps 1-3 complete, Sub-step 4 (Specifications) next.
> **Scope:** 60% of SDE2 interview JPA surface — relationships, pagination, custom queries, dynamic filters, projections, N+1 fix, locking.
> **Started:** 2026-12-13
> **Expected:** ~10h across Sub-steps 1-7

---

## Scope

Product-service me real production JPA features build karna — interview-grade coverage. Converting flat entity to a relational model with Category, then layering advanced querying patterns.

**End of MT-P3 deliverable:**
- Category entity + bidirectional relationship with Product
- Paginated list endpoint (with abuse protection)
- Custom queries via @Query (JPQL + native SQL)
- Dynamic filtering via Specifications
- Lightweight projections for list views
- N+1 problem demo + @EntityGraph fix
- Optimistic + Pessimistic locking demos

---

## Sub-step map

| # | Topic | Hours | Status |
|---|---|---|---|
| 1 | Category entity + @ManyToOne + bidirectional @OneToMany + Flyway V2 + V3 cleanup | 2h | ✅ |
| 2 | Pagination + Sorting (Pageable, Page<T>, PageResponse) | 1.5h | ✅ |
| 3 | @Query — JPQL + native SQL | 2h | ✅ |
| 4 | Specifications — dynamic filter endpoint | 2h | ⏳ |
| 5 | Projections — interface-based + DTO-based | 1h | ⏳ |
| 6 | N+1 demo + @EntityGraph fix | 1.5h | ⏳ |
| 7 | Optimistic (@Version) + Pessimistic (@Lock) locking | 1h | ⏳ |

---

## Sub-step 1 — Category entity + bidirectional @ManyToOne

### Files created
- `category/CategoryEntity.java` — new entity
- `category/CategoryRepository.java` — JpaRepository + findByName/existsByName
- `db/migration/V2__create_categories_and_add_product_fk.sql` — schema + FK
- `db/migration/V3__drop_legacy_category_column.sql` — cleanup

### Files modified
- `product/ProductEntity.java` — added `@ManyToOne(fetch=LAZY, optional=false) @JoinColumn(nullable=false) CategoryEntity category`
- `product/dto/request/CreateProductRequest.java` — `String category` → `Long category` (FK ID)
- `product/dto/response/ProductResponse.java` — added `Long category` + renamed to `String categoryName` (friendly name)
- `product/ProductMapper.java` — `toEntity(request, category)` now takes 2 params; `toResponse` reads nested entity.getCategory().getName()
- `product/ProductServiceImpl.java` — injected CategoryRepository, lookup category before mapping

### Concepts introduced

#### 1. `@ManyToOne` fetch type gotcha
Default is `EAGER` — surprising and dangerous. Always set `fetch = FetchType.LAZY` explicitly on `@ManyToOne` to prevent accidental JOIN on every parent query and N+1 risk when iterating.

#### 2. `optional = false` vs `nullable = false` (both needed)
- **`optional = false`** (on `@ManyToOne`) — ORM-level, fails fast pre-persist, enables INNER JOIN optimization
- **`nullable = false`** (on `@JoinColumn`) — DB-level DDL, enforced by MySQL on ALL writes (Java, SQL scripts, DBA)
- **Belt + suspenders pattern** — defense in depth

#### 3. Bidirectional relationships (user preference locked 2026-12-13)
```java
// Owning side (Product):
@ManyToOne(fetch = LAZY, optional = false)
@JoinColumn(name = "category_id", nullable = false)
private CategoryEntity category;

// Inverse side (Category):
@OneToMany(mappedBy = "category", fetch = LAZY)
private List<ProductEntity> products = new ArrayList<>();
```
- `mappedBy = "category"` → Category is NOT the owner; just a view
- **NO cascade** on category-product (products don't share lifecycle with category)
- **NO `final`** on collection — Hibernate needs to swap in `PersistentBag` proxy
- Cascade comes in order-service (Order→OrderItem aggregate)

#### 4. Flyway data migration pattern — 3-step for NOT NULL column
Can't `ADD COLUMN category_id BIGINT NOT NULL` on populated table.
Step 1: `ADD COLUMN ... BIGINT` (nullable)
Step 2: `UPDATE ... SET category_id = ...` (backfill)
Step 3: `MODIFY ... BIGINT NOT NULL` (enforce)
+ `ADD CONSTRAINT FOREIGN KEY ...` (FK)

This is a mini-version of the zero-downtime schema migration pattern — Phase 7C revisits.

#### 5. Conditional seed (idempotent migration)
```sql
INSERT INTO categories (name, ...)
SELECT 'Uncategorized', ...
FROM DUAL
WHERE EXISTS (SELECT 1 FROM products);
```
Seeds only if products table has rows needing backfill. Fresh envs stay clean.

#### 6. Never edit applied migrations (Flyway rule)
V2 created schema. When we needed to drop legacy `category` VARCHAR column, we made **V3** instead of editing V2. Flyway checksum validation would fail otherwise.

### Bugs caught in this sub-step

- **Constructor name typo** `JwksProperties` (as constructor instead of class name) — would've been missed without `final` fields forcing compile error
- **`final List<ProductEntity>` bug** — Hibernate can't swap in PersistentBag proxy
- **`cascade = CascadeType.ALL` on Category → Product** — would delete products when category deleted (wrong!). Removed; cascade deferred to order-service aggregate.
- **Legacy `category` VARCHAR column not dropped** — caused `"Field 'category' doesn't have a default value"` on INSERT. Fixed via V3.
- **CategoryRepository method typo** — `getByName` + `existsByEmail` (copy-paste from UserRepository). Fixed to `findByName` + `existsByName`.

### Q&A from session

**Q: `optional = false` kya hai, `nullable = false` kya hai?**
A: Different layers — optional is ORM (Java), nullable is DB (SQL schema). Use BOTH (defense in depth).

**Q: Bidirectional kyun chahiye?**
A: User preference for learning context; see both sides to understand the complete relationship. Industry best practice is actually unidirectional for simpler mental model, but accepted trade-off for pedagogy.

**Q: Cascade later explain karenge?**
A: Yes — order-service me Order→OrderItem aggregate is natural cascade example. Here (product-category) cascade would be harmful.

**Q: Prod me migration me seed data dalni chahiye?**
A: Mostly NO. Conditional seed (via `WHERE EXISTS`) is pragmatic compromise for bootstrap-required rows. Separate R__ migrations OR application-level bootstrap (ApplicationRunner) for cleaner approach.

---

## Sub-step 2 — Pagination + Sorting

### Files modified
- `product/ProductService.java` interface — added `PageResponse<ProductResponse> getProducts(Pageable)`
- `product/ProductServiceImpl.java` — implements with `@Transactional(readOnly=true)`
- `product/ProductController.java` — `@GetMapping` (base path) with `Pageable pageable` parameter
- `application.properties` — `spring.data.web.pageable.max-page-size=100` + `default-page-size=20`

### Concepts introduced

#### 1. `Pageable` auto-binding
Spring's `PageableArgumentResolver` binds `?page=X&size=Y&sort=field,direction` automatically. No `@RequestParam` needed.

#### 2. `Page<T>` return type
From `JpaRepository.findAll(Pageable)` — **free inheritance, no code to write**. Includes:
- `.getContent()` — list of items
- `.getNumber()` — current page index (0-based)
- `.getSize()` — requested size
- `.getNumberOfElements()` — actual count in THIS page (vs size which is MAX)
- `.getTotalElements()` — TOTAL across all pages
- `.getTotalPages()` — total page count
- `.hasNext()` / `.hasPrevious()` — nav flags

#### 3. Two SQL queries per paginated call
```sql
-- Query 1: content (paginated)
SELECT * FROM products ORDER BY ? LIMIT 20 OFFSET 0

-- Query 2: count (for metadata)
SELECT COUNT(*) FROM products
```

#### 4. `@Transactional(readOnly = true)` on read methods
- Hints Hibernate: skip dirty tracking, no flush before commit
- DB-level: some drivers optimize read-only transactions
- **Always set on list/get methods**
- Without it: LazyInitializationException on LAZY access outside transaction boundary

#### 5. `Page<T>.map(Function)` — element-wise transform preserving metadata
```java
Page<ProductEntity> page = ...;
Page<ProductResponse> mapped = page.map(mapper::toResponse);
// map() calls toResponse(entity) N times (once per content element)
// Returns new PageImpl with transformed content + SAME pageable metadata
```

Under the hood: iterates content via stream, applies function, wraps in new PageImpl.

#### 6. `max-page-size` config (security)
```properties
spring.data.web.pageable.max-page-size=100
```
Without cap: attacker sends `?size=10000000` → OOM crash. Industry standard: 50-200.

### The "pain demo" (Phase 2B)

Seeded 1000 products via SQL script, hit naive `findAll()` endpoint:
- Response: ~500KB JSON
- Server memory: all 1000 entities + all 1000 DTOs
- DB: full table scan
- Client render: 2-10s

Refactored to pagination → 20 items in response, ~20KB, instant.

### Bugs caught

- **Missing `@Transactional(readOnly=true)` on getProducts()** → LazyInitializationException when toResponse() accessed `entity.getCategory().getName()` outside transaction
- **Wrong field mapping in manual PageResponse constructor** — `getTotalPages()` passed to page position, `getNumberOfElements()` passed to totalElements position. Classic record-constructor ordering bug. Fixed by matching all 7 fields correctly OR using `PageResponse.from(page.map(...))` factory.

### Q&A from session

**Q: Factory `PageResponse.from()` vs manual constructor?**
A: Factory DRY-er, less bug-prone. But manual is OK if willing to pay the duplication cost for visibility.

**Q: `page.map(mapper::toResponse)` me whole Page kaise map hota hai?**
A: `.map()` iterates ONLY the content list, calling function once per element. Metadata (pageNumber, totalElements, etc.) is copied separately by Spring internally. Function has no knowledge of pagination fields.

**Q: `.map()` behind-the-scenes code?**
A:
```java
List<U> newContent = getContent().stream().map(converter).toList();
return new PageImpl<>(newContent, getPageable(), getTotalElements());
```

---

## Sub-step 3 — @Query (JPQL + Native SQL)

### Files modified
- `product/ProductRepository.java` — added 3 custom query methods
- `product/ProductService.java` interface — added 3 methods
- `product/ProductServiceImpl.java` — implemented 3 methods (with `@Transactional(readOnly=true)`)
- `product/ProductController.java` — added 3 endpoints

### Concepts introduced

#### 1. When derived queries aren't enough
- Complex joins
- Aggregate functions
- Subqueries
- Custom ORDER BY with computed values
- Updates / deletes

#### 2. JPQL vs SQL
**JPQL** operates on entity classes + field names:
```jpql
SELECT p FROM ProductEntity p WHERE p.price > :min
```
- Portable across DB dialects
- Field names refactor-friendly
- Traverses relationships via `.` notation (auto-generates joins)

**SQL** operates on tables + columns, DB-specific.

#### 3. `@Query` syntax
```java
@Query("SELECT p FROM ProductEntity p WHERE p.price BETWEEN :min AND :max")
Page<ProductEntity> findByPriceRange(
    @Param("min") BigDecimal min,
    @Param("max") BigDecimal max,
    Pageable pageable);
```

#### 4. Named params (`:name`) vs positional (`?1`)
Named preferred — self-documenting, order-independent, refactor-safe.

#### 5. Relationship traversal in JPQL
```jpql
SELECT p FROM ProductEntity p WHERE p.category.name = :categoryName
```
`p.category.name` → JPA walks Product → Category → name. Generates `INNER JOIN categories c ON p.category_id = c.id` automatically.

#### 6. Native SQL via `nativeQuery = true`
```java
@Query(
    value = "SELECT * FROM products WHERE LOWER(name) LIKE LOWER(CONCAT('%', :q, '%'))",
    countQuery = "SELECT COUNT(*) FROM products WHERE LOWER(name) LIKE LOWER(CONCAT('%', :q, '%'))",
    nativeQuery = true
)
Page<ProductEntity> searchByNameLike(@Param("q") String q, Pageable pageable);
```

**`countQuery` MANDATORY** with native + `Page<T>` return. Spring can't auto-derive for native SQL.

**Trade-offs:** DB-specific features available (full-text search, window functions) but loses portability.

#### 7. `@Modifying` for update/delete
```java
@Modifying
@Query("UPDATE ProductEntity p SET p.price = p.price * :factor WHERE p.category.id = :categoryId")
int bulkUpdatePriceByCategory(@Param("categoryId") Long categoryId, @Param("factor") BigDecimal factor);
```
Must be inside `@Transactional` (read-write). Bypasses JPA lifecycle — no entity callbacks, no cache sync.

### Bugs caught

- **`countQuery` using `SELECT *` instead of `SELECT COUNT(*)`** — Spring tries to cast result to Long, fails silently
- **Service method calling wrong repo method** — copy-paste bug where `searchByNameLike` called `findByCategoryName` instead. Wrong results until fixed.

### First-Level Cache (Persistence Context) deep insight

Discovered organically when seeded 1000 products (all same category):
- 1 products query
- Only 2 category queries (not 1000!)

**Reason:** Hibernate's session-scoped cache deduplicates by (Class, ID). All products pointing to category_id=1 → only one SELECT for Category#1, rest are cache hits.

**With diverse category_id values across products → full N+1 unfolds (1 + N queries).**

This cache is per-`@Transactional` method, cleared when session ends.

### Q&A from session

**Q: N+1 kya hai?**
A: `1 parent query + N child queries` pattern. Classic LAZY association access in loop/stream/serialization.

**Q: Hibernate ne 2 queries kyun ki (1000 nahi)?**
A: First-level cache deduplicates. Lucky escape due to test data pattern (all same category). Production with diverse categories → full N+1.

**Q: `countQuery` kab chahiye?**
A: For native queries with `Page<T>` — mandatory. For JPQL with `Page<T>` — auto-derived. For `List<T>` return — never needed.

---

## Interview framing (consolidating sub-steps 1-3)

### 3-minute pitch

> *"I built a paginated product listing endpoint with Spring Data JPA. First established the data model — bidirectional `@ManyToOne` from Product to Category with `fetch=LAZY, optional=false` on the Java side plus `nullable=false` on the DB side as defense-in-depth. Schema evolution done via Flyway with the 3-step migration pattern: add nullable column, backfill from a conditional seed row, enforce NOT NULL, add FK constraint. Also cleaned up a legacy varchar column in a follow-up V3 migration — never editing already-applied migrations because of Flyway's checksum discipline.*
>
> *For the listing endpoint, started with naive `findAll()` returning `List<T>` — seeded 1000 products and demo'd the pain: 500KB response, full table scan, LAZY-loading inside stream map throwing LazyInitializationException without `@Transactional(readOnly=true)`. Then refactored to paginated `Page<T>` via `JpaRepository.findAll(Pageable)` — two queries now (data + count), capped page size via `spring.data.web.pageable.max-page-size=100` for abuse protection.*
>
> *Beyond derived query methods, added three `@Query` endpoints — JPQL for a price range (`BETWEEN`), JPQL with relationship traversal for category name filter (`p.category.name = :name` auto-generates join), and a native SQL search via `MATCH ... AGAINST` with explicit `countQuery` since Spring can't auto-derive for native queries. Observed Hibernate's first-level cache deduplicating category lookups when test data was homogeneous — important mental model for understanding when N+1 bites in production vs stays hidden in dev."*

### Follow-up Q&A

**Q: Difference between `optional=false` and `nullable=false`?**
> *"`optional=false` on `@ManyToOne` is ORM-level — Hibernate fails fast before DB round-trip, enables INNER JOIN optimization. `nullable=false` on `@JoinColumn` affects DDL and provides DB-level enforcement that protects against ALL writers (ORM, raw SQL scripts, DBAs, other applications). Belt and suspenders — different layers, different guarantees, both cheap to apply."*

**Q: Why unidirectional ManyToOne is industry preference?**
> *"Simpler mental model — one owner side, no mappedBy/cascade/orphan complexity. More importantly, `@OneToMany` collections encourage unbounded navigation like `category.getProducts()` which breaks pagination. Repository queries like `findByCategoryId(id, pageable)` are paginated, indexed, composable with other filters. I chose bidirectional for learning context in this project, with explicit `NO cascade` since products survive category deletion."*

**Q: Why was there no N+1 even with LAZY?**
> *"Hibernate's first-level cache (session-scoped) deduplicates entity loads by (Class, ID). My seed data had 1000 products but all shared one category — so after the first Category lookup, subsequent accesses hit the cache. In production with diverse category assignments, full N+1 unfolds. First-level cache is a nice accident, not a design pattern — always fix with `@EntityGraph`, `JOIN FETCH`, or DTO projection."*

**Q: JPQL vs native SQL trade-offs?**
> *"JPQL is portable across DB dialects, type-aware (validates entity names at startup), and supports relationship traversal via dot notation. Use for most queries. Native SQL for DB-specific features — MySQL full-text search, PostgreSQL window functions, specific hints. Native requires explicit `countQuery` when paginating because Spring can't safely rewrite arbitrary SQL. Rule: JPQL by default; native as escape hatch."*

**Q: Why is `@Transactional(readOnly=true)` necessary even for reads?**
> *"Two reasons: (1) keeps Hibernate session open throughout the method, so LAZY-loaded associations resolve during DTO mapping — otherwise `entity.getCategory().getName()` throws LazyInitializationException, (2) performance hint — Hibernate skips dirty-check reconciliation on method exit, DB driver may optimize connection behavior. Always set on read methods."*

---

## Pending (Sub-steps 4-7)

- Specifications — dynamic multi-field filter (`?category=X&minPrice=Y&maxPrice=Z`)
- Projections — interface-based + DTO-based for lightweight list views
- N+1 explicit demo + @EntityGraph fix
- @Version optimistic locking + concurrent update scenario
- @Lock pessimistic locking demo

---

## Reference

- Identity-v2 MT28 pattern — refresh token entity used similar `@ManyToOne` bidirectional (parent reference)
- Spring Data JPA reference: [https://docs.spring.io/spring-data/jpa/reference/](https://docs.spring.io/spring-data/jpa/reference/)
- Flyway docs: [https://documentation.red-gate.com/fd/](https://documentation.red-gate.com/fd/)
