# MT1 — pom.xml + Maven setup

**One-liner:** write the Maven `pom.xml` for a Spring Boot 3.3.5 identity-service with the exact dependency surface the entire project will build on.

**Phase:** 1 — Foundations
**Depends on:** nothing (this is the very first MT)
**Enables:** MT2 onwards — nothing compiles without `pom.xml`.

---

## 1. Context — where we are in the build

Fresh Spring Initializr-generated project. Default `pom.xml` has sensible defaults but is missing the dependencies this project needs (JWT, Flyway, Validation, Lombok, MySQL) and includes some you don't want. Goal: produce a clean `pom.xml` representing the final dependency set.

**Expected starting state:**
```
identity-service/
├── pom.xml                                  ← you'll rewrite this
├── src/
│   ├── main/
│   │   ├── java/com/commerce/identity/
│   │   │   └── IdentityServiceApplication.java   (Spring Initializr default)
│   │   └── resources/
│   │       └── application.properties               (we'll rewrite in MT2)
│   └── test/
│       └── java/com/commerce/identity/
│           └── IdentityServiceApplicationTests.java (default)
└── mvnw / mvnw.cmd / .mvn/                  (Maven wrapper, keep)
```

---

## 2. Why we need this

Three reasons the `pom.xml` matters:

1. **Dependency surface = project scope.** Every library we add defines part of what the service can do and brings transitive dependencies. Adding wrong = jar hell. Missing = compile fails. We want **exactly** what we need, no more.
2. **Spring Boot version pins everything downstream.** Spring Boot 3.3.5 → Jackson 2 world (not Jackson 3), Jakarta EE 10 (not javax), Hibernate 6.5, Spring Security 6. Pin wrong = incompatible snippets from the internet.
3. **Lombok annotation processing** must be correctly wired in the compiler plugin, else `@Getter`/`@Builder` compile but produce no bytecode — baffling runtime failures.

---

## 3. Core concepts

### What `spring-boot-starter-parent` does
Parent POM that provides:
- Default plugin configurations (compiler, Surefire, Jar, Spring Boot Maven plugin).
- Dependency management: a BOM of **version-pinned** dependencies so your `<dependencies>` can omit `<version>` for Spring-ecosystem artifacts.
- Default build properties (Java version via Maven property, UTF-8 encoding, etc.).

**Why this matters:** you don't need to pin versions for `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, etc. Parent manages it.

### Starter vs direct dependency
- **Starter** (`spring-boot-starter-*`) = curated bundle. Pulls in multiple related libs with compatible versions.
- **Direct** = you add one specific lib yourself (e.g., `mysql-connector-j`, `jjwt-api`).

**Rule:** prefer starters where they exist (web, data-jpa, security, validation, actuator, test). Add direct deps for things Spring doesn't bundle (JWT, specific drivers).

### `<scope>` meanings
- (default) `compile` — on classpath for compile + runtime + tests.
- `runtime` — only runtime + tests (not compile). Good for drivers/impls where only the API is referenced in code.
- `test` — tests only.
- `provided` — compile + tests, but provided by the runtime container (we don't use this in Spring Boot apps).

**Why `jjwt-impl` and `jjwt-jackson` are `runtime`:** your code only references `jjwt-api` types. The impl + Jackson bridge are loaded via ServiceLoader at runtime. Keeping them `runtime` prevents accidental compile-time coupling to internal classes.

**Why `mysql-connector-j` is `runtime`:** your code uses JDBC/JPA abstractions, never the driver class directly.

### Lombok annotation processing
Lombok generates bytecode at compile time via annotation processing. Spring Boot 3.3.5's parent configures Lombok as an optional dependency, but the annotation processor must be registered with `maven-compiler-plugin` explicitly, otherwise annotations silently become no-ops.

### Spring Boot Maven plugin
Produces the executable "fat jar" with `java -jar identity-service.jar` capability. Not strictly needed to compile — needed to **package and run**.

---

## 4. Your task

Rewrite `pom.xml` from scratch (don't incrementally edit the Initializr default — the structure is easier to get right fresh).

**Required specs:**

### 4.1 Parent + coordinates
- Parent: `spring-boot-starter-parent` version `3.3.5` with `<relativePath/>` empty (so Maven resolves from the central repo).
- GroupId: `com.commerce`
- ArtifactId: `identity-service`
- Version: `0.0.1-SNAPSHOT`
- Name + description: free text.

### 4.2 Properties
- `java.version` = `21`
- A property for the jjwt version — pin to `0.13.0` so all three jjwt artifacts stay in sync.

### 4.3 Dependencies

Must include (all `compile` scope unless noted):

| Dependency | GroupId | Scope |
|---|---|---|
| spring-boot-starter-web | org.springframework.boot | compile |
| spring-boot-starter-data-jpa | org.springframework.boot | compile |
| spring-boot-starter-security | org.springframework.boot | compile |
| spring-boot-starter-validation | org.springframework.boot | compile |
| spring-boot-starter-actuator | org.springframework.boot | compile |
| spring-boot-starter-test | org.springframework.boot | test |
| spring-boot-configuration-processor | org.springframework.boot | optional=true |
| lombok | org.projectlombok | optional=true |
| mysql-connector-j | com.mysql | **runtime** |
| flyway-core | org.flywaydb | compile |
| flyway-mysql | org.flywaydb | compile |
| jjwt-api | io.jsonwebtoken | compile (use `${jjwt.version}`) |
| jjwt-impl | io.jsonwebtoken | **runtime** (use `${jjwt.version}`) |
| jjwt-jackson | io.jsonwebtoken | **runtime** (use `${jjwt.version}`) |

**Why `optional=true` on configuration-processor:** it generates `META-INF/spring-configuration-metadata.json` for IDE autocomplete on `@ConfigurationProperties`. Not needed by consumers of your artifact; only needed at build time.

**Why `optional=true` on lombok:** Lombok is a compile-time annotation processor; its runtime presence isn't required by downstream consumers.

### 4.4 Build plugins
- `spring-boot-maven-plugin` from `org.springframework.boot` (no extra config needed — parent handles it).
- `maven-compiler-plugin` with explicit `annotationProcessorPaths` for Lombok. (Without this, Lombok's annotation processor is NOT discovered on modern Maven versions and your `@Getter`/`@Builder` generate nothing.)

### 4.5 Final acceptance before moving on
- `mvn clean compile` succeeds with no warnings about missing processors.
- `mvn dependency:tree | head -40` lists Spring Boot 3.3.5 artifacts.
- No `<version>` on starters (parent manages).
- jjwt artifacts all three present with the same `${jjwt.version}` property.

---

## 👇 Spoilers below. Attempt the task above first. 👇

---

## 5. Progressive hints

### Hint tier 1 — direction only

- Parent POM dictates Spring Boot's version boundaries; your `<dependencies>` can omit `<version>` for anything the parent manages.
- jjwt is NOT managed by Spring Boot's parent — you must pin its version yourself. Create a Maven property so all three jjwt artifacts share one version string.
- Lombok's annotation processor needs explicit registration under the compiler plugin on modern Maven; adding it only as a dependency silently skips the processor.

### Hint tier 2 — specific APIs

- Parent coordinate: `org.springframework.boot:spring-boot-starter-parent:3.3.5`. Use `<relativePath/>` empty.
- Define `<jjwt.version>0.13.0</jjwt.version>` under `<properties>`. Reference as `${jjwt.version}` in each jjwt artifact.
- `<scope>runtime</scope>` on: `mysql-connector-j`, `jjwt-impl`, `jjwt-jackson`.
- `<optional>true</optional>` on: `lombok`, `spring-boot-configuration-processor`.
- Compiler plugin: `org.apache.maven.plugins:maven-compiler-plugin`, inside `<configuration>` add `<annotationProcessorPaths>` with a `<path>` entry for Lombok. (Lombok version will be `${lombok.version}` — the property is set by Spring Boot's parent, so you don't define it.)

### Hint tier 3 — pseudocode skeleton

```xml
<project ...>
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>
    </parent>

    <groupId>com.commerce</groupId>
    <artifactId>identity-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <name>...</name>
    <description>...</description>

    <properties>
        <java.version>21</java.version>
        <jjwt.version>0.13.0</jjwt.version>
    </properties>

    <dependencies>
        <!-- Spring Boot starters (web, data-jpa, security, validation, actuator, test) -->
        <!-- Lombok optional -->
        <!-- configuration-processor optional -->
        <!-- MySQL driver runtime -->
        <!-- Flyway core + mysql -->
        <!-- jjwt-api compile, jjwt-impl runtime, jjwt-jackson runtime -->
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <!-- spring-boot-maven-plugin -->
            </plugin>
            <plugin>
                <!-- maven-compiler-plugin with annotationProcessorPaths for lombok -->
            </plugin>
        </plugins>
    </build>
</project>
```

---

## 6. Code reveal

### `pom.xml`
```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>
    </parent>
    <groupId>com.commerce</groupId>
    <artifactId>identity-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <name>identity-service</name>
    <description>Identity service skeleton for the Commerce platform</description>
    <properties>
        <java.version>21</java.version>
        <jjwt.version>0.13.0</jjwt.version>
    </properties>
    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-actuator</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-mysql</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-api</artifactId>
            <version>${jjwt.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-impl</artifactId>
            <version>${jjwt.version}</version>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>io.jsonwebtoken</groupId>
            <artifactId>jjwt-jackson</artifactId>
            <version>${jjwt.version}</version>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-configuration-processor</artifactId>
            <optional>true</optional>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                            <version>${lombok.version}</version>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

---

## 7. Line-by-line explanation

### Header
```xml
<project xmlns="http://maven.apache.org/POM/4.0.0" ...>
    <modelVersion>4.0.0</modelVersion>
```
XML schema declaration + POM model version. `4.0.0` is the current (and only) POM format. Boilerplate — don't tweak.

### Parent block
```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.5</version>
    <relativePath/>
</parent>
```
- Inherits Spring Boot's dependency management, plugin management, and default configurations.
- `3.3.5` pins the Spring Boot generation → fixes Jackson 2 (not 3), Jakarta EE 10, Hibernate 6.5, Spring Security 6.
- Empty `<relativePath/>` tells Maven NOT to look for a parent POM on the local filesystem — go straight to the central repo. Common gotcha: omitting this makes Maven waste time scanning `../pom.xml`.

### Coordinates
```xml
<groupId>com.commerce</groupId>
<artifactId>identity-service</artifactId>
<version>0.0.1-SNAPSHOT</version>
```
- `com.commerce` → the overall project namespace. All 6 microservices share this.
- `identity-service` → the artifact name. Must be unique within the group.
- `0.0.1-SNAPSHOT` → `-SNAPSHOT` suffix indicates "under development, re-resolve from the latest build." Non-SNAPSHOT versions are immutable in Maven Central.

### Properties
```xml
<properties>
    <java.version>21</java.version>
    <jjwt.version>0.13.0</jjwt.version>
</properties>
```
- `java.version=21` → Spring Boot parent reads this and configures the compiler plugin to target Java 21. Our codebase uses records (14+), pattern matching (21), text blocks (15+) — all gated on this.
- `jjwt.version` → a project-local property so all three `jjwt-*` artifacts stay in lockstep. Mixing jjwt versions is a notorious footgun; one property fixes it.

### Starter dependencies (compile scope, no version)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>
```
- **No `<version>`** — the parent's dependency management handles it. Hardcoding would create drift and defeat the parent's purpose.
- **`-starter-web`** → brings `spring-webmvc`, Tomcat (embedded), Jackson, validation hooks. One starter = one line, gets you an HTTP server.

Similarly:
- `spring-boot-starter-data-jpa` → Hibernate + Spring Data JPA abstractions. Needed for `@Entity`, `JpaRepository`.
- `spring-boot-starter-security` → Spring Security core + web filters. Needed for `SecurityConfig`, `AuthenticationManager`, `UserDetailsService`.
- `spring-boot-starter-validation` → Hibernate Validator + Jakarta Bean Validation API. Enables `@NotBlank`, `@Valid`, etc.
- `spring-boot-starter-actuator` → `/actuator/*` endpoints (`health`, `prometheus` later).

### Lombok (optional)
```xml
<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <optional>true</optional>
</dependency>
```
- Lombok generates bytecode (getters, builders, constructors) at compile time via annotation processing.
- **`<optional>true</optional>`** — doesn't propagate to consumers of this artifact. A downstream service depending on identity-service doesn't need Lombok on its classpath.
- Lombok's version is managed by Spring Boot's parent via `${lombok.version}` — we reference that property in the compiler plugin block below.

### MySQL driver (runtime)
```xml
<dependency>
    <groupId>com.mysql</groupId>
    <artifactId>mysql-connector-j</artifactId>
    <scope>runtime</scope>
</dependency>
```
- Our code uses JDBC/JPA abstractions (`DataSource`, `EntityManager`) — never the driver class directly.
- **`runtime` scope** → not on the compile classpath, but on the runtime + test classpaths. Prevents accidental coupling to driver-specific APIs.
- **Note the `com.mysql` groupId** (not `mysql:mysql-connector-java` — that's the old pre-8.0 coordinate).

### Spring Boot test (test scope)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
</dependency>
```
- Bundles JUnit 5, Mockito, AssertJ, Spring Test, MockMvc, Testcontainers hooks.
- `test` scope = compile classpath for tests only.

### Flyway (compile scope)
```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-mysql</artifactId>
</dependency>
```
- `flyway-core` → migration engine.
- `flyway-mysql` → MySQL-specific SQL dialect support. Required separately as of Flyway 9+.
- Versions managed by Spring Boot's parent.

### JJWT trio (API compile, impl + jackson runtime)
```xml
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
    <version>${jjwt.version}</version>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>
    <version>${jjwt.version}</version>
    <scope>runtime</scope>
</dependency>
```
- jjwt uses a 3-artifact split: API (public types), impl (service-loaded implementations), serializer (Jackson/Gson/Orgjson adapter).
- Code only references `jjwt-api` types (`Jwts`, `Claims`, `JwtException`). The `impl` + `jackson` artifacts are discovered via `ServiceLoader` at runtime.
- **Why `runtime` for impl + jackson:** stops you from accidentally importing `io.jsonwebtoken.impl.*` internals, which would break on jjwt upgrades.
- All three share `${jjwt.version}` — upgrading = change one number.

### Configuration processor (optional)
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-configuration-processor</artifactId>
    <optional>true</optional>
</dependency>
```
- Generates `META-INF/spring-configuration-metadata.json` at compile time.
- Enables IDE autocomplete on `@ConfigurationProperties` fields in `application.properties`.
- `optional=true` → doesn't propagate; downstream consumers don't need it.

### Build plugins

```xml
<plugin>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-maven-plugin</artifactId>
</plugin>
```
- Produces the executable fat jar. Enables `mvn spring-boot:run`.
- Parent configures execution bindings; we just activate.

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-compiler-plugin</artifactId>
    <configuration>
        <annotationProcessorPaths>
            <path>
                <groupId>org.projectlombok</groupId>
                <artifactId>lombok</artifactId>
                <version>${lombok.version}</version>
            </path>
        </annotationProcessorPaths>
    </configuration>
</plugin>
```
- **Critical for Lombok to work.** Without this, annotation processor is not discovered on modern Maven, and Lombok annotations become silent no-ops.
- `${lombok.version}` references the property set by Spring Boot's parent — we don't define it ourselves.
- `annotationProcessorPaths` is a sealed list for annotation processors; adding Lombok here guarantees discovery regardless of classpath order.

---

## 8. Acceptance criteria

- [ ] `mvn clean compile` passes with no WARNINGs about missing annotation processors.
- [ ] `mvn dependency:tree | head -30` shows Spring Boot 3.3.5 artifacts in the tree.
- [ ] No `<version>` tags on any Spring Boot starter.
- [ ] jjwt artifacts all three present and all three use `${jjwt.version}`.
- [ ] `mysql-connector-j`, `jjwt-impl`, `jjwt-jackson` all have `<scope>runtime</scope>`.
- [ ] `lombok` and `spring-boot-configuration-processor` both have `<optional>true</optional>`.
- [ ] `maven-compiler-plugin` has `<annotationProcessorPaths>` with Lombok.

---

## 9. Verification

```bash
# Compile — the primary signal
mvn clean compile

# Expected tail output:
# [INFO] BUILD SUCCESS
# [INFO] Total time:  <seconds>

# Dependency tree — confirm versions and scopes
mvn dependency:tree

# Grep for Spring Boot version — should show 3.3.5
mvn dependency:tree | grep "org.springframework.boot:spring-boot:" | head -1

# Confirm jjwt pinning
mvn dependency:tree | grep "io.jsonwebtoken"

# Expected: all three jjwt artifacts at 0.13.0

# Confirm Lombok annotation processing works (quickest smoke test)
# Add a trivial Lombok class, compile, inspect bytecode:
mkdir -p /tmp/lomboktest
cat > /tmp/lomboktest/Smoke.java <<'EOF'
import lombok.Data;
@Data public class Smoke { private String x; }
EOF
# (not fully end-to-end — real check: write any @Getter class in src/main/java,
#  compile, and inspect that the method is generated via javap)
```

---

## 10. Interview Q&A

**Q: Why pin jjwt as a property instead of inline versions?**
**A:** jjwt publishes three artifacts (api, impl, jackson) that must share a version — mixing them triggers `NoClassDefFoundError` at runtime because the impl's internal classes change across minor versions. Using one Maven property means a version upgrade is one edit. Inlining three versions invites drift.

**Q: Why is `mysql-connector-j` scoped `runtime` and not `compile`?**
**A:** The code never imports driver-specific types — JPA and `DataSource` are the abstractions. `runtime` scope keeps it off the compile classpath, which prevents accidental coupling to driver internals. It's still on the runtime and test classpaths, which is where JDBC actually needs it.

**Q: Why do you need the explicit `maven-compiler-plugin` block if Spring Boot's parent already configures compilation?**
**A:** The parent sets the Java target and encoding, but modern Maven requires annotation processors to be registered via `annotationProcessorPaths` on the compiler plugin to be discovered. Without this block, Lombok's annotation processor is silently skipped, and `@Getter`/`@Builder` generate nothing — a baffling symptom because the code compiles but behaves as if the annotations aren't there.

**Q: What does `<optional>true</optional>` on Lombok actually do?**
**A:** It stops the dependency from propagating to consumers. If another service depends on this artifact, Lombok doesn't get pulled into their classpath. Lombok is a build-time concern — downstream code sees the generated methods, not the annotations, so the dependency has no runtime value for them.

**Q: Why `<relativePath/>` empty on the Spring Boot parent?**
**A:** The empty `relativePath` tells Maven to resolve the parent from the repository (Maven Central or configured mirrors) instead of a sibling filesystem POM. In a monorepo you might point `relativePath` at a shared parent POM; in a single-service repo, empty is correct and faster — Maven doesn't scan the filesystem looking for a parent.

**Q: Why did you choose Spring Boot 3.3.5 specifically?**
**A:** 3.3.5 is on Spring Boot 3.x — Jakarta EE 10 (not `javax.*`), Hibernate 6.5, Spring Security 6, Jackson 2 ecosystem. 3.4+ introduces further changes; 3.5 enters Jackson 3 territory. Pinning to 3.3.5 gives us the stable, well-documented stack that most 2026 tutorials and reference projects target. Upgrades are a separate decision — pinning avoids drift during the build.

**Q: What's the difference between a Spring Boot "starter" and a regular dependency?**
**A:** A starter is a curated meta-dependency that pulls in multiple related libraries with versions compatible with Spring Boot's generation. `spring-boot-starter-web` brings in Spring MVC, Tomcat, Jackson, and validation hooks as one unit. A regular dependency like `jjwt-api` is a single library you depend on yourself, with version management as your responsibility (or via a property/BOM).

---

## 11. Common pitfalls

1. **Hardcoding `<version>` on Spring Boot starters** — breaks the parent's dependency management; drift creeps in silently.
2. **Omitting `<relativePath/>`** on the parent — Maven wastes time scanning the filesystem; sometimes picks up stale local POMs.
3. **Missing `maven-compiler-plugin` annotation-processor block** — Lombok annotations compile but generate nothing; runtime `NoSuchMethodError`.
4. **Mixing jjwt versions** — `jjwt-api` 0.12.x with `jjwt-impl` 0.13.x = runtime failures because internal class names changed.
5. **Using `com.fasterxml.jackson:jackson-databind` directly** — pulled in by `spring-boot-starter-web`, so direct dependency is redundant and can cause version drift. Let the starter manage it.
6. **Using the old `mysql:mysql-connector-java` coordinate** — the artifact moved to `com.mysql:mysql-connector-j` after 8.0. Old coordinate still exists on Maven Central but is unmaintained.
7. **Omitting `<optional>true</optional>` on Lombok** — propagates Lombok to every consumer of your artifact; polluting their classpath.
8. **Adding `jjwt-impl` or `jjwt-jackson` as `compile` scope** — exposes impl internals to your code, breaks on jjwt minor upgrades.
9. **Forgetting `spring-boot-starter-validation`** — `@Valid` and `@NotBlank` compile but don't do anything because Hibernate Validator isn't on the classpath. Classic silent-no-op.
10. **Confusing `test` with `provided` scope** — `provided` is for container-provided deps (servlet-api on a WAR); Spring Boot apps never use it.

---

## 12. What NOT to memorize

- Exact XML schema URL for `<project xmlns=...>`. IDE autocompletes.
- Verbatim artifact coordinates (`org.springframework.boot:spring-boot-starter-web`). IDE autocompletes from the registry.
- The compiler plugin's `annotationProcessorPaths` XML tree shape. Copy-paste from any Lombok project.
- Current latest versions of anything.

**Memorize instead:**
- Starter-vs-direct dependency decision rule.
- `compile` vs `runtime` vs `test` vs `provided` scope semantics.
- Why `<optional>true</optional>` matters for propagation.
- Why annotation processors need explicit compiler-plugin registration.
- The 3-artifact split of jjwt and why they must share a version.
- Spring Boot's parent is a BOM — pinning the parent version pins everything downstream.

---

## 13. Related files

| File | Role in MT1 |
|---|---|
| `pom.xml` | The only file touched. Everything builds on this. |
| `src/main/java/com/commerce/identity/IdentityServiceApplication.java` | Spring Initializr default — unchanged in MT1. |

**MASTER_PLAN pointer:** mark `MT1` in `docs/claude/MASTER_PLAN.md` section 5, Phase 1, as done once `mvn clean compile` passes.
