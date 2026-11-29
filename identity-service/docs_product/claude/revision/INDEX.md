# Product (Catalog) Service — Revision Notes (Hinglish)

> Revision notes for the product/catalog service build. **One file per MT.** Each file covers ALL concepts taught during that micro-task — Hinglish explanations, code snippets, interview framings, pitfalls.

**Started:** 2026-11-26
**Convention:** `MT{N}_{slug}.md` — one file per micro-task.

---

## Notes by MT

| MT | File | Topics covered | Status |
|---|---|---|---|
| **MT1** | [MT1_project_scaffolding.md](MT1_project_scaffolding.md) | `@SpringBootApplication` meta-annotation, package-placement trap, `SpringApplication.run()` bootstrap flow, Maven Wrapper | ✅ |
| **MT2** | [MT2_config_layering.md](MT2_config_layering.md) | Profile-based config layering, property source precedence, 12-Factor principle #3, `@Value` vs `@ConfigurationProperties` (teaser), common pitfalls | ✅ |
| **MT3** | [MT3_base_entity_and_auditing.md](MT3_base_entity_and_auditing.md) | `@MappedSuperclass`, entity inheritance patterns, JPA auditing (Spring Data vs Hibernate), `@EnableJpaAuditing` + `@EntityListeners` pair, `Instant` vs `LocalDateTime`, MySQL 8 driver defaults, dialect auto-detection, OSIV anti-pattern, `ddl-auto` strategies | ✅ |
| **MT4** | [MT4_flyway_v1_migration.md](MT4_flyway_v1_migration.md) | DB migration tooling, versioned migrations, schema ownership (Flyway vs Hibernate), `flyway_schema_history`, checksum immutability, MySQL design (DECIMAL for money, DATETIME(6), utf8mb4, named constraints), production recovery from checksum mismatch | ✅ |
| **MT5** | [MT5_common_layer.md](MT5_common_layer.md) | Custom exception hierarchy, abstract `BusinessException`, `@RestControllerAdvice`, `@ExceptionHandler` resolution order, Java records for DTOs, generics, static factory conventions (`of` vs `from`), two validation code paths (MethodArgumentNotValid vs ConstraintViolation), 500-response security, `jakarta.*` vs `javax.*`, `spring-boot-starter-validation` dep | ✅ |
| **MT6** | [MT6_product_entity.md](MT6_product_entity.md) | First concrete entity: `@Entity`+`@Table`, column mapping (name/nullable/length/precision/scale/columnDefinition), `BigDecimal` for money, `TEXT` columns, Lombok constructor access modifiers with `@Builder`, entity immutability (no `@Setter`), package-by-feature structure, `@AllArgsConstructor(PRIVATE) + @NoArgsConstructor(PROTECTED) + @Builder` pattern | ✅ |
| **MT7** | [MT7_product_repository.md](MT7_product_repository.md) | Spring Data JPA interface pattern, dynamic proxy generation, `SimpleJpaRepository` backing impl + its `EntityManager` use, JpaRepository hierarchy (CrudRepository → PagingAndSorting → JpaRepository), query method derivation, `existsBy*` optimization, `JpaSpecificationExecutor` for dynamic filtering | ✅ |
| **MT8** | [MT8_dtos_request_response.md](MT8_dtos_request_response.md) | Request vs Response DTO separation, Jakarta Bean Validation annotations, `@NotBlank` vs `@NotNull` vs `@NotEmpty`, `@Positive` vs `@Min` for BigDecimal, custom validation messages, DTO sub-package structure (`dto/request/` + `dto/response/`), implicit `@Valid` wiring preview | ✅ |
| **MT9** | [MT9_service_and_mapper.md](MT9_service_and_mapper.md) | Interface/impl separation, constructor DI via `@RequiredArgsConstructor` + `final` fields, `@Transactional` placement (service layer) + readOnly flag + propagation, self-invocation gotcha, mapper as `@Component` (not static), record accessor vs Lombok getter, business logic placement, race-condition awareness + DB UNIQUE as final defense | ✅ |
| **MT10** | [MT10_product_controller.md](MT10_product_controller.md) | `@RestController`, URL versioning + prefix, RESTful URL design (nouns only, no verbs), `@PostMapping`/`@GetMapping`, `@RequestBody @Valid` wiring, 201 Created + Location header pattern, `ServletUriComponentsBuilder` context-aware URI, `ResponseEntity` vs direct return, `@Validated` class-level + `@Positive` param, interface injection (Dependency Inversion), idempotency | ✅ |

---

## How to use

- Order mein padho — baad wale MTs build karte hain pehle wali pe.
- Har note self-contained hai: concept + code + interview framings + pitfalls.
- Interview framings end mein zaroor pado — ye SDE2 bar ka differentiator hain.
- Agar doubt → bolo, deep dive karte hain.

## Related

- `../MASTER_PLAN.md` — overall project roadmap + MT build order.
- `../tutorials/` — step-by-step build tutorials (English).
- `../../identity-service/docs/claude/revision/` — identity-service revision series (HS256→RS256 Hinglish lessons, 7 parts).
- `../../identity-service/docs/claude/notes/` — identity-service per-MT notes (English).
