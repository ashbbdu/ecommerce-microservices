# MT1 — `pom.xml` rewrite

## One-line summary
Pin to Spring Boot 3.3.5 LTS, use correct SB 3.x starter names, scope dependencies right, declare Lombok annotation processor explicitly.

---

## Core decisions

| Choice | Reason |
|---|---|
| **Spring Boot 3.3.5 LTS** (not 4.x) | 4.x moved Jackson to `tools.jackson.*`. 90% of middleware still assumes Jackson 2 (`com.fasterxml.jackson.*`). LTS = more Stack Overflow answers + library compatibility. |
| **`spring-boot-starter-web`** (not `-webmvc`) | `-webmvc` is SB 4 preview naming — doesn't exist in 3.x. |
| **`spring-boot-starter-test`** (one starter) | Transitively includes JUnit 5 + Mockito + AssertJ + JsonPath + Hamcrest + test autoconfigure for `@WebMvcTest` / `@DataJpaTest` / `@SpringBootTest`. |
| **MySQL driver `runtime`** | Never imported directly; `DriverManager` loads it reflectively. No reason on compile classpath. |
| **jjwt split: api/impl/jackson** | `api` = compile, `impl` + `jackson` = `runtime`. Discovery via `ServiceLoader`. Deliberate API/impl separation. |
| **Lombok `<optional>true</optional>`** | Generated at compile time → not needed at runtime. `optional=true` prevents transitive leakage to consumers. |
| **`annotationProcessorPaths`** on compiler plugin | Java 9+ discipline — explicit processor registration vs. classpath discovery. |
| **`<jjwt.version>` property** | DRY — three artifacts stay in lockstep via one bump. |

---

## Maven scope cheat sheet (memorize)

| Scope | Compile | Runtime | Test | In packaged JAR? |
|---|---|---|---|---|
| `compile` (default) | ✅ | ✅ | ✅ | ✅ |
| `runtime` | ❌ | ✅ | ✅ | ✅ |
| `test` | ❌ | ❌ | ✅ | ❌ |
| `provided` | ✅ | ❌ | ✅ | ❌ |

---

## Interview Q&A

**Q: Why `runtime` scope on MySQL driver?**
**A:** Never imported directly — JDBC loads it reflectively via `DriverManager`/Hibernate dialect lookup. Keeping it off the compile classpath enforces that discipline.

**Q: Why pin a specific Spring Boot version instead of using latest?**
**A:** Reproducible builds + LTS has the biggest ecosystem of tested libraries + proven migration path. Latest moves fast and library compat is a lottery.

**Q: What does `<optional>true</optional>` on Lombok do?**
**A:** Two things. Lombok generates bytecode at compile time, so the runtime JAR doesn't need it. `optional=true` prevents transitive dependency leakage — downstream consumers of my artifact don't inherit Lombok.

---

## Gotchas
- `${lombok.version}` is managed by `spring-boot-dependencies` BOM — no need to pin manually.
- `flyway-core` groupId is `org.flywaydb`, NOT `org.springframework.boot`.
- Always verify version existence against Maven Central before declaring deprecated — I did get this wrong once.

---

## Maven lifecycle commands

```bash
mvn clean package -DskipTests    # clean → compile → test-compile → package (JAR), skip test exec
mvn spring-boot:run              # runs the fat JAR via plugin
java -jar target/*.jar           # runs the standalone fat JAR
mvn wrapper:wrapper              # generates ./mvnw (Maven wrapper for reproducible builds)
```

`-DskipTests` compiles tests but doesn't run them. `-Dmaven.test.skip=true` doesn't even compile — use rarely.
