# MT-P3 — Spring Data JPA Advanced

> **Status:** ✅ CLOSED (as of 2026-12-15). Sub-steps 1-6 complete. Sub-step 7 (Locking) DEFERRED to Phase 7B Testcontainers where concurrency can be properly demo'd.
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
| 4 | Specifications — dynamic filter endpoint | 2h | ✅ |
| 5 | Projections | — | 📦 folded into Sub-step 6 |
| 6 | N+1 problem demo + @EntityGraph fix + 6 other techniques documented | 2h | ✅ |
| 7 | Optimistic (@Version) + Pessimistic (@Lock) locking | 2h | 📦 DEFERRED to Phase 7B Testcontainers (needs concurrent test harness) |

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

## Sub-step 4 — Specifications (Dynamic Filters) ✅

### Files
- `product/ProductSpecifications.java` (NEW) — utility class with 4 static spec factory methods
- `product/ProductService.java` interface — unified `getProducts(...)` with optional filter params
- `product/ProductServiceImpl.java` — spec composition via `Specification.where().and()` chain
- `product/ProductController.java` — consolidated `GET /products` with `@RequestParam(required=false)` filters

### 4 Specification factory methods
- `hasCategory(String name)` — `cb.equal(root.get("category").get("name"), name)` → JOIN categories + WHERE c.name = ?
- `priceAtLeast(BigDecimal min)` — `cb.greaterThanOrEqualTo(root.get("price"), min)` → WHERE p.price >= ?
- `priceAtMost(BigDecimal max)` — `cb.lessThanOrEqualTo(root.get("price"), max)` → WHERE p.price <= ?
- `nameContains(String q)` — `cb.like(cb.lower(root.get("name")), "%" + q.toLowerCase() + "%")` → WHERE LOWER(p.name) LIKE ?

Each returns `null` when filter value absent — Spring handles gracefully in composition.

### Concepts introduced

#### 1. `JpaSpecificationExecutor<T>` interface
Repository extends this → inherits `findAll(Specification, Pageable)`, `findOne(Specification)`, `count(Specification)`.

#### 2. Specification composition
```java
Specification.where(hasCategory(cat))    // identity if null
    .and(priceAtLeast(min))              // skipped if null
    .and(priceAtMost(max))
    .and(nameContains(q));
```
Dynamic WHERE emerges — only non-null specs contribute conditions.

#### 3. Entity path navigation in CriteriaBuilder
- `root.get("category").get("name")` → auto-generates INNER JOIN (optional=false)
- `cb.lower(path)` → wraps column in `LOWER()`
- Methods use entity field names, NOT DB column names

#### 4. Bind parameters = SQL injection safe
All CriteriaBuilder methods use bind parameters (?) automatically. Values are never interpolated as SQL text.

#### 5. REST-ful single endpoint with optional filters
```
GET /api/v1/products                       → unfiltered paginated
GET /api/v1/products?categoryName=X        → filtered by category
GET /api/v1/products?minPrice=100&q=abc    → combined filters
```
One endpoint. N optional query params. Resource-oriented URL.

#### 6. @PageableDefault with tie-breaker sort
```java
@PageableDefault(size=10, page=0, sort={"createdAt", "id"}, direction=ASC)
```
`id` tie-breaker ensures deterministic pagination — prevents same row appearing on multiple pages when timestamps collide.

### Bugs caught in this sub-step

- **`priceAtMost` initially used `greaterThanOrEqualTo`** — classic copy-paste from `priceAtLeast`. Fixed to `lessThanOrEqualTo`.
- **Unused `ProductFilterRequest` imports** — stale from exploration of DTO-binding approach. Left for later cleanup.

### Q&A from session

**Q: Products aur categories kaise linked hai?**
A: DB level → FK `products.category_id` → `categories.id`. Entity level → `@ManyToOne CategoryEntity category` via `@JoinColumn(name="category_id")`. Specifications use entity-level navigation — `root.get("category").get("name")` — Hibernate translates to SQL JOIN using the FK mapping metadata.

**Q: Entity vs DTO confusion**
A: Specifications operate on ENTITY graph (ProductEntity → category reference). DTOs come AFTER query returns, produced by mapper layer. Specification lambda has no DTO awareness.

**Q: "filter" endpoint name vs just "list"?**
A: REST-ful choice is single `GET /products` with optional query params — "filter" is a verb, not a resource. Final design: consolidated into main GET endpoint. Legacy `/price-range`, `/category-name`, `/by-name` kept as pedagogical examples showing @Query techniques.

### Interview talking points ⭐

**Q: When Specifications vs @Query?**
> *"Specifications for dynamic filters where any combination applies — a search page with optional category, price range, text. Writing @Query for each combo is 2^N methods. Specifications compose predicates at runtime, giving single method, N combinations. @Query is better for fixed, single-purpose queries with complex joins or DB-specific features."*

**Q: Null handling in composition?**
> *"Factory methods return null when filter value is absent. `Specification.where(null)` returns an identity — composing with it has no effect. Service code composes unconditionally without null-checks: `where(filterA).and(filterB).and(filterC)` — if any is null, it's silently omitted from WHERE. Elegant data-driven design."*

**Q: How does `root.get('category').get('name')` translate to SQL?**
> *"Hibernate reads the `@ManyToOne @JoinColumn(name='category_id')` metadata on ProductEntity, recognizes `category` as an association, auto-generates `INNER JOIN categories c ON p.category_id = c.id`. Chaining `.get('name')` navigates into the Category entity, accessing `c.name` column. JOIN type is determined by `optional` attribute — false → INNER, true → LEFT OUTER. Field names in `.get()` are entity field names, not DB column names — JPA bridges via mapping metadata."*

**Q: Can Specifications cause N+1?**
> *"Yes — Specifications only build WHERE clause, don't affect FETCH strategy. LAZY associations on returned entities still trigger separate queries when accessed. Fix: combine Specifications with `@EntityGraph` on the repo method, OR pair with DTO projections that fetch needed columns in one query."*

### Code highlight — full composition pattern

```java
@Override
@Transactional(readOnly = true)
public PageResponse<ProductResponse> getProducts(
        String categoryName, BigDecimal minPrice, BigDecimal maxPrice, String q,
        Pageable pageable) {
    
    Specification<ProductEntity> filter = Specification
            .where(ProductSpecifications.hasCategory(categoryName))
            .and(ProductSpecifications.priceAtLeast(minPrice))
            .and(ProductSpecifications.priceAtMost(maxPrice))
            .and(ProductSpecifications.nameContains(q));
    
    Page<ProductEntity> products = productRepository.findAll(filter, pageable);
    // ... map to PageResponse
}
```

---

## Pagination optimization — advanced knowledge (not implemented, interview-ready)

Current implementation uses `Page<T>` which fires 2 queries: one for content + one for COUNT. Trade-offs + alternatives:

### Alternatives

| Approach | Queries | Supports jump | totalElements | Use case |
|---|---|---|---|---|
| `Page<T>` (current) | 2 | ✅ | ✅ | Admin UIs, "N results" display |
| `Slice<T>` | 1 (fetches size+1 to detect hasNext) | ❌ | ❌ | Infinite scroll, mobile feeds |
| Cursor pagination | 1 | ❌ | ❌ | Public APIs (Stripe, GitHub pattern) |
| Window `COUNT(*) OVER()` | 1 | ✅ | ✅ | Advanced, DB-specific, measure first |
| Approx COUNT via DB stats | 1 + near-instant | ✅ | ~✅ | Google-style "about X results" |

### Key trade-offs

- **Deep pagination** — OFFSET 10000 LIMIT 20 reads 10,020 rows then discards 10,000. Cursor (`WHERE id > ?`) uses index seek, same cost at any depth.
- **Count on filtered queries** — COUNT(*) with WHERE still scans matching rows. Index covering the filter columns makes it fast.
- **Concurrent inserts** — OFFSET-based pagination can miss/duplicate rows if INSERTs happen between pages. Cursor-based is immune.

### Why we stay with Page<T>

- Standard, familiar in interviews
- Our data (~1K rows) → COUNT is sub-millisecond
- UI needs `totalPages` for "Page X of Y"

### When to switch

1. Table > 1M rows + deep paging → `Slice<T>` or cursor
2. Public API / infinite scroll → cursor
3. "About X results" UX acceptable → approx COUNT via DB stats

### Interview talking points ⭐

**Q: How do you optimize pagination for a 100M-row table?**
> *"Primary move: cursor-based pagination — `WHERE id > :last_id` uses the PK index for O(log n) lookup, same cost regardless of page depth. OFFSET is linear — page 100K means reading 2M rows. Drop COUNT query entirely with `Slice<T>` + 'load more' UX, OR approximate via DB statistics for 'about X results' display. Index the filter + sort columns together (composite index). If users really need 'jump to page N', accept the tail-latency and cache aggregated count tables with periodic refresh."*

**Q: `Page<T>` vs `Slice<T>` vs cursor?**
> *"`Page<T>` is 2 queries — expected default for admin dashboards with 'Page X of Y' UI. `Slice<T>` fires only the data query (fetches `size+1` rows internally to compute hasNext) — 50% fewer queries, loses totalElements. Cursor-based uses `WHERE id > :cursor` — no COUNT, no OFFSET, constant-time at any depth; ideal for public APIs and infinite scroll but loses page-jump functionality."*

---

## Sub-step 6 — N+1 Problem + 7 Fix Techniques ✅

### Problem statement

**N+1 query problem:** Fetching N parent entities and then accessing their LAZY association N times → triggers N child queries. Total queries: `N + 1`.

**Formula:**
```
1 (parent query) + N (child queries, one per parent) = N + 1
```

Cost scales linearly with data → kills performance at scale.

### Root cause — LAZY + loop/stream/serialization

```java
List<Product> products = productRepo.findAll();  // Query 1
for (Product p : products) {
    p.getCategory().getName();  // Each triggers 1 query = Query 2..N+1
}
```

### Why first-level cache masks N+1 in dev

Hibernate session cache deduplicates by `(Class, ID)`. If all 100 products point to same Category#1, only 1 category query fires. **Prod with diverse references → full N+1 unfolds.**

**Rule:** Never rely on first-level cache to mask N+1. Fix it structurally.

---

### Demo in product-service (reproduced 2026-12-15)

**Setup:**
- Diversified product data: 1006 products spread across 10 categories via `UPDATE products SET category_id = FLOOR(1 + RAND() * 10)`
- Enabled `logging.level.org.hibernate.SQL=DEBUG`
- Hit `GET /api/v1/products?size=20`

**Result BEFORE fix:**
- 1 products query (SELECT p.* ... LIMIT 20)
- 8 unique categories accessed → 8 category SELECTs (first-level cache deduped within page)
- 1 COUNT query
- **Total: 10 queries**

**Scales badly:** 100 products across 100 categories = 102 queries.

---

### Fix applied — `@EntityGraph`

**File:** `ProductRepository.java`

```java
@EntityGraph(attributePaths = {"category"})
@Override
Page<ProductEntity> findAll(Specification<ProductEntity> spec, Pageable pageable);
```

**Result AFTER fix:** 10 → 2 queries
```sql
-- Query 1: data with JOIN
SELECT p.*, c.* FROM products p
LEFT JOIN categories c ON c.id = p.category_id
WHERE ... ORDER BY ... LIMIT 20

-- Query 2: count (pagination metadata)
SELECT COUNT(*) FROM products p WHERE ...
```

**80% reduction. Single-line fix.**

---

### Why `@ManyToOne` fix is clean but `@OneToMany` isn't

**Scalar association (`@ManyToOne` / `@OneToOne`):**
- 1 parent = 1 row in JOIN result
- LIMIT 20 → exactly 20 products returned
- JOIN FETCH works cleanly

**Collection association (`@OneToMany` / `@ManyToMany`):**
- 1 parent with N children = N rows in JOIN result (row duplication)
- LIMIT 20 slices mid-collection → corrupts data boundaries
- Hibernate warns `HHH000104` and falls back to in-memory pagination (OOM risk at scale)

**Rule:** JOIN FETCH / @EntityGraph works for scalar associations, NOT for collections with pagination.

---

### 7 N+1 Fix Techniques (comprehensive)

#### 1. `@EntityGraph` ⭐ PRIMARY (70% of real usage)

Declarative fetch override on repository method.

```java
@EntityGraph(attributePaths = {"category"})
@Override
Page<ProductEntity> findAll(Specification<ProductEntity> spec, Pageable pageable);
```

**When to use:**
- `@ManyToOne` / `@OneToOne` associations
- Works with inherited methods, derived queries, Specifications
- Default choice unless there's a specific reason to use something else

**Trade-offs:**
- ✅ Works with pagination naturally (scalar assoc)
- ✅ Keeps LAZY default globally
- ✅ Declarative — annotation-based
- ❌ Fails silently with `@OneToMany` + Pageable (collection fetch warning)
- ❌ Static paths — not truly dynamic

**Generates:** `LEFT OUTER JOIN` (safer default regardless of `optional`)

---

#### 2. JPQL `JOIN FETCH` (< 5% usage)

Explicit fetch join inside `@Query`.

```java
@Query("""
    SELECT p FROM ProductEntity p
    JOIN FETCH p.category
    WHERE p.price BETWEEN :min AND :max
""")
Page<ProductEntity> findByPriceRangeWithCategory(
    @Param("min") BigDecimal min,
    @Param("max") BigDecimal max,
    Pageable pageable);
```

**When to use:**
- Already writing custom `@Query` for other reasons (complex JOIN, projection)
- Want INNER JOIN semantics explicit

**Trade-offs:**
- ✅ Fine-grained control inline with query
- ❌ Lives inside query string — not reusable across methods
- ❌ Same collection + Pageable restriction as @EntityGraph

**Rule:** @EntityGraph is preferred unless you already have a custom query.

---

#### 3. Batch Loading (manual IN-clause) ⭐ MANDATORY for @OneToMany + Pageable

Two separate queries, group in memory.

**Pattern (will apply in order-service):**
```java
@Override
@Transactional(readOnly = true)
public PageResponse<OrderResponse> list(OrderFilterRequest filter, Pageable pageable) {
    // Query 1: fetch parent page (pagination works since no JOIN)
    Page<OrderEntity> orders = orderRepository.findAll(
            OrderSpecifications.filter(filter), pageable);
    
    List<Long> orderIds = orders.getContent().stream()
            .map(OrderEntity::getId).toList();
    
    // Query 2: fetch ALL children for these parents (IN clause, no pagination)
    List<OrderItemEntity> items = orderIds.isEmpty()
            ? List.of()
            : orderItemRepository.findByOrderIdIn(orderIds);
    
    // Group children by parent ID
    Map<Long, List<OrderItemEntity>> itemsByOrder = items.stream()
            .collect(Collectors.groupingBy(i -> i.getOrder().getId()));
    
    // Assemble DTOs
    List<OrderResponse> content = orders.getContent().stream()
            .map(order -> {
                OrderResponse dto = toOrderResponse(order);
                dto.setItems(itemsByOrder.getOrDefault(order.getId(), List.of())
                        .stream().map(this::toItemResponse).toList());
                return dto;
            }).toList();
    
    return new PageResponse<>(content, orders.getNumber(), orders.getSize(),
            orders.getTotalElements(), orders.getTotalPages(),
            orders.hasNext(), orders.hasPrevious());
}
```

**When to use:**
- `@OneToMany` or `@ManyToMany` + Pageable
- JOIN FETCH triggers `HHH000104` warning
- Any time collection cardinality would break pagination

**Trade-offs:**
- ✅ Only reliable pagination for parent-with-collection
- ✅ 2 queries total (vs N+1), bounded by page size
- ❌ Manual boilerplate (helper method per aggregate)
- ❌ Not a Spring Data one-liner
- ❌ Empty parent-ID list check required (`IN ()` is SQL error)

**Interview framing:** "The one case where @EntityGraph won't help — must manually paginate parents, batch-fetch children."

---

#### 4. `@BatchSize` (< 2% but underrated)

Hibernate automatic batch fetching on LAZY association.

```java
@ManyToOne(fetch = FetchType.LAZY)
@BatchSize(size = 20)
private CategoryEntity category;
```

**How it works:**
Instead of 20 individual `SELECT ... WHERE id = ?` queries when 20 LAZY proxies are accessed, Hibernate batches into one:
```sql
SELECT * FROM categories WHERE id IN (?, ?, ..., 20 values)
```

**When to use:**
- Legacy code where refactoring to @EntityGraph is risky
- Global "safety net" for accidental LAZY access
- Works with both `@ManyToOne` and `@OneToMany` (unlike JOIN FETCH)

**Trade-offs:**
- ✅ Zero query refactoring needed
- ✅ Catches accidental N+1 everywhere
- ❌ Many devs don't know this annotation exists
- ❌ Fires only after first LAZY access — not proactive
- ❌ Batches may not align with actual access pattern

**Interview depth signal** when mentioned.

---

#### 5. `@Fetch(FetchMode.SUBSELECT)` (< 1%)

Hibernate automatic subquery for collection LAZY loads.

```java
@OneToMany(mappedBy = "order")
@Fetch(FetchMode.SUBSELECT)
private List<OrderItemEntity> items;
```

**How it works:**
When first LAZY collection access happens, Hibernate issues one subquery for ALL parents seen so far:
```sql
SELECT * FROM order_items
WHERE order_id IN (SELECT id FROM orders WHERE ...)
```

**When to use:**
- @OneToMany collection + want automatic batching without manual code
- Alternative to batch loading when you can modify the entity

**Trade-offs:**
- ✅ Automatic, no manual query
- ❌ Fires only when collection accessed
- ❌ Subquery can be inefficient on large datasets
- ❌ Niche — rarely reach for

---

#### 6. DTO Projection (20% usage, growing)

Bypass entity materialization entirely.

```java
public record ProductListItem(
    Long id,
    String name,
    BigDecimal price,
    String categoryName
) {}

@Query("""
    SELECT new com.commerce.catalog.product.dto.response.ProductListItem(
        p.id, p.name, p.price, c.name
    )
    FROM ProductEntity p JOIN p.category c
""")
Page<ProductListItem> findAllAsListItem(Pageable pageable);
```

**When to use:**
- Read-only list views
- Only need subset of fields (memory + bandwidth savings)
- Want Jackson-direct serialization (no mapper)

**Trade-offs:**
- ✅ Single query, no entity materialization, no LAZY concerns
- ✅ Only fetches needed columns
- ❌ Can't use for writes/updates (not managed entities)
- ❌ Constructor expression verbose (fully-qualified class name)
- ❌ Not easily combined with Specifications

---

#### 7. Second-level cache (10% of apps, not per-method)

Cross-session entity cache.

```java
@Entity
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class CategoryEntity { ... }
```

Requires Hibernate second-level cache provider (Hazelcast, Caffeine, EHCache, etc.).

**How it works:**
First LAZY access → DB query → cached entity. Subsequent sessions hit cache instead of DB. N+1 accidentally mitigated for cached entities.

**When to use:**
- Reference data (categories, countries, currencies, feature flags)
- Rarely-written-to tables
- Platform-level decision, not per-endpoint pattern

**Trade-offs:**
- ✅ Dramatic speedup for cached reads
- ❌ Significant setup effort (provider config, serialization, expiry policy)
- ❌ Cache-invalidation complexity (stale reads if misconfigured)
- ❌ Not strictly an N+1 fix — operational optimization

**Phase 7C scope.**

---

### Decision tree (what SDE2s actually use)

```
Need to fetch an association?
    │
    ├─ @ManyToOne / @OneToOne?
    │       │
    │       ├─ Need full entity? → @EntityGraph    ⭐ 70%
    │       └─ List endpoint, slim DTO? → DTO Projection  ⭐ 20%
    │
    ├─ @OneToMany with Pageable?
    │       └─ Batch loading (manual IN)           ⭐ 5-7%
    │
    └─ Legacy code / global safety net?
            └─ @BatchSize                          ⭐ rare but useful
```

**95% of real decisions = 3 techniques.** Rest are specialists' tools.

---

### Interview framing ⭐

**Q: How do you handle N+1 in Spring Boot?**
> *"Primary tool: `@EntityGraph` on repository methods — declarative fetch override that works with Specifications, derived queries, and inherited methods. Default for `@ManyToOne` associations. For read-heavy list endpoints where I don't need the full entity, I use DTO projections via JPQL constructor expressions — fewer columns, no LAZY proxy concerns, Jackson-friendly. For `@OneToMany` with pagination — the one case where JOIN FETCH won't work due to in-memory pagination fallback — I use a batch-loading pattern: paginate parents in query 1, fetch all children via IN-clause in query 2, assemble DTOs with grouped children. Three techniques cover 95% of real cases. Hibernate has `@BatchSize` and second-level cache for deeper optimization, but that's typically a platform-level decision."*

**Q: Why can't @EntityGraph fix @OneToMany + Pageable?**
> *"Collection associations cause row duplication in the JOIN result — one parent with N children produces N rows. When you apply LIMIT to that JOIN result, you slice across parent-child boundary and get partial data. Hibernate detects this via HHH000104 warning and falls back to in-memory pagination — fetches the entire result set, then paginates in Java heap. OOM risk at scale. The clean fix is batch loading: paginate parents in query 1 (no JOIN), fetch children via IN-clause in query 2."*

**Q: First-level cache masking N+1 in dev — what's the risk?**
> *"Hibernate's session cache deduplicates by (Class, ID). If all 100 products point to Category#1 in dev test data, only one Category query fires — looks fine. In production with diverse references, full N+1 unfolds. First-level cache is a lucky accident, not a design pattern. Always structurally fix N+1, verify via SQL logs or query count assertions in tests, don't rely on cache deduplication."*

**Q: @BatchSize vs @EntityGraph?**
> *"@EntityGraph is proactive — fetches association eagerly in the main query. @BatchSize is reactive — fires only when LAZY association is accessed, then batches subsequent accesses into fewer queries. @EntityGraph is cleaner for known access patterns; @BatchSize is a global safety net for unknown or legacy access patterns. In new code, prefer @EntityGraph. @BatchSize shines in legacy codebases where refactoring queries is risky."*

### Code highlights

**product-service fix (applied):**
```java
@EntityGraph(attributePaths = {"category"})
@Override
Page<ProductEntity> findAll(Specification<ProductEntity> spec, Pageable pageable);
```

**order-service pattern (will apply):**
```java
// Query 1: paginate parents
Page<OrderEntity> orders = orderRepository.findAll(spec, pageable);
List<Long> orderIds = orders.getContent().stream().map(OrderEntity::getId).toList();

// Query 2: batch children via IN
List<OrderItemEntity> items = orderIds.isEmpty()
    ? List.of()
    : orderItemRepository.findByOrderIdIn(orderIds);

// Group + assemble
Map<Long, List<OrderItemEntity>> itemsByOrder = items.stream()
    .collect(Collectors.groupingBy(i -> i.getOrder().getId()));
```

---

## Pending (Sub-step 7)
- Projections — interface-based + DTO-based for lightweight list views
- N+1 explicit demo + @EntityGraph fix
- @Version optimistic locking + concurrent update scenario
- @Lock pessimistic locking demo

---

## Reference

- Identity-v2 MT28 pattern — refresh token entity used similar `@ManyToOne` bidirectional (parent reference)
- Spring Data JPA reference: [https://docs.spring.io/spring-data/jpa/reference/](https://docs.spring.io/spring-data/jpa/reference/)
- Flyway docs: [https://documentation.red-gate.com/fd/](https://documentation.red-gate.com/fd/)
