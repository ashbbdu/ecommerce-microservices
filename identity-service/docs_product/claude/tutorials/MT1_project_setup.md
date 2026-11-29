# MT1 — Project scaffolding + pom.xml + main class

**One-liner:** create the entire product-service skeleton from zero — directory tree, `pom.xml`, and the Spring Boot main class — such that `mvn spring-boot:run` boots a (contextless but valid) Spring application on port 8082.

**Phase:** 1 — Foundations
**Depends on:** nothing (this is the first MT of the service)
**Enables:** MT2 onwards — nothing compiles without pom.xml + main class.

---

## 1. Context — where we are in the build

You are standing in a nearly empty directory:
```
~/Documents/Personal/ecommerce-microservice/product-service/
├── .project                 (Eclipse metadata, ignore)
└── docs/claude/             (this tutorial series)
```

**No `pom.xml`, no `src/`, no code.** By the end of MT1, you'll have a buildable Spring Boot 3.3.5 project with the standard Maven layout and a running (but empty-functionality) application.

**Important:** we're NOT using Spring Initializr. You're creating every file by hand because:
1. Teaches you the exact minimum of what Spring Boot needs to boot.
2. Prevents Initializr from adding opinionated defaults you don't want.
3. Confidence boost — "I can build a Spring Boot project from scratch" is a legit SDE2 answer.

---

## 2. Why we need this

Three reasons MT1 is non-trivial:

1. **Maven's directory contract.** Maven looks in exact paths for sources (`src/main/java/`), resources (`src/main/resources/`), tests (`src/test/java/`). Miss by one char → "no sources found." You need to know the layout cold.

2. **`@SpringBootApplication` triggers everything.** This single annotation enables component scanning, auto-configuration, and makes the class the bootable entry point. Without it, you have Java files that never boot.

3. **Package layout = scan scope.** `@SpringBootApplication` scans **its own package and subpackages**. Put the main class in the wrong package → your `@Service` and `@RestController` beans silently never get picked up. This is a very common beginner trap.

---

## 3. Core concepts

### 3.1 Maven standard directory layout

```
project-root/
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/           ← Java sources
│   │   └── resources/      ← application.properties, SQL migrations, static files
│   └── test/
│       ├── java/           ← test sources
│       └── resources/      ← test-only resources
└── target/                 ← build output (gitignored)
```

**Learn these paths.** The entire Maven ecosystem assumes them. You CAN override via `<build><sourceDirectory>` in pom.xml, but 99.9% of projects don't — follow convention.

### 3.2 Package naming convention

Java package names reflect reverse-DNS of the owning org:
- `com.commerce.identity` → owned by `commerce.com`, identity service.
- `com.commerce.catalog` → same org, catalog service.

**For this project:** `com.commerce.catalog` (even though the artifactId is `product-service`, the service's domain concept is "catalog"). This mirrors identity's `com.commerce.identity` pattern.

The directory layout mirrors the package:
```
src/main/java/com/commerce/catalog/CatalogServiceApplication.java
                 ↑           ↑              ↑
                 com        .commerce      .catalog     ClassName
```

### 3.3 `@SpringBootApplication` — what it actually does

Composite annotation = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan`.

- **`@Configuration`** — this class defines Spring beans (via `@Bean` methods, if any).
- **`@EnableAutoConfiguration`** — Spring Boot scans the classpath, finds auto-config classes (e.g., `DataSourceAutoConfiguration`), and conditionally wires beans based on what's present.
- **`@ComponentScan`** — scans the class's package AND all subpackages for `@Component`, `@Service`, `@Repository`, `@RestController`, etc.

**Why main class in the TOP-LEVEL package matters:**
- Main class at `com.commerce.catalog.CatalogServiceApplication` → scans `com.commerce.catalog.*` (everything).
- Main class at `com.commerce.catalog.config.CatalogServiceApplication` → scans only `com.commerce.catalog.config.*` → misses the rest.

### 3.4 `SpringApplication.run(...)`

Boots the application:
1. Creates `ApplicationContext`.
2. Registers all discovered beans.
3. Starts embedded Tomcat (because `spring-boot-starter-web` is on classpath).
4. Returns `ConfigurableApplicationContext` reference (we usually ignore the return).

---

## 4. Your task

### 4.1 Create the Maven directory tree

From inside `~/Documents/Personal/ecommerce-microservice/product-service/`, create:

```
pom.xml
src/main/java/com/commerce/catalog/
src/main/resources/
src/test/java/com/commerce/catalog/
.gitignore
```

**Hint for terminal users:**
```bash
mkdir -p src/main/java/com/commerce/catalog
mkdir -p src/main/resources
mkdir -p src/test/java/com/commerce/catalog
touch pom.xml .gitignore
```

### 4.2 Write `pom.xml`

Target: **Spring Boot 3.3.5, Java 21.**

Dependencies to include (versions managed by parent except where noted):

| Dependency | GroupId | Scope | Notes |
|---|---|---|---|
| `spring-boot-starter-web` | org.springframework.boot | compile | Embedded Tomcat + Spring MVC |
| `spring-boot-starter-data-jpa` | org.springframework.boot | compile | Hibernate + Spring Data |
| `spring-boot-starter-security` | org.springframework.boot | compile | We'll need it for MT14-15 |
| `spring-boot-starter-validation` | org.springframework.boot | compile | `@NotBlank`, `@Valid` |
| `spring-boot-starter-actuator` | org.springframework.boot | compile | `/actuator/health` |
| `spring-boot-starter-test` | org.springframework.boot | test | JUnit 5 + Mockito + MockMvc |
| `lombok` | org.projectlombok | optional=true | Compile-time annotation processor |
| `spring-boot-configuration-processor` | org.springframework.boot | optional=true | IDE autocomplete on @ConfigurationProperties |
| `mysql-connector-j` | com.mysql | **runtime** | JDBC driver |
| `flyway-core` | org.flywaydb | compile | Migration engine |
| `flyway-mysql` | org.flywaydb | compile | MySQL dialect for Flyway 9+ |
| `jjwt-api` | io.jsonwebtoken | compile | JWT verification (pin to 0.13.0) |
| `jjwt-impl` | io.jsonwebtoken | **runtime** | pin to 0.13.0 |
| `jjwt-jackson` | io.jsonwebtoken | **runtime** | pin to 0.13.0 |

**Required pom structure:**
- Parent: `spring-boot-starter-parent` 3.3.5, `<relativePath/>` empty.
- Coordinates: `com.commerce:product-service:0.0.1-SNAPSHOT`.
- Properties: `java.version=21`, `jjwt.version=0.13.0`.
- Build plugins:
  - `spring-boot-maven-plugin` (parent configures it; just include).
  - `maven-compiler-plugin` with `annotationProcessorPaths` for Lombok. **Without this, `@Getter`/`@Builder` silently generate nothing.**

**Reference:** identity-service's `pom.xml` is a near-copy. Only `artifactId` + `description` + `name` differ.

### 4.3 Write the main class

File path:
```
src/main/java/com/commerce/catalog/CatalogServiceApplication.java
```

Must:
- Be in package `com.commerce.catalog`.
- Have `@SpringBootApplication` annotation.
- Have `public static void main(String[] args)` calling `SpringApplication.run(CatalogServiceApplication.class, args)`.
- Nothing else.

### 4.4 Write `.gitignore`

Minimum entries (same as identity):
```
target/
.idea/
*.iml
.vscode/
*.log
HELP.md
```

Add anything else you know you'll want ignored.

### 4.5 Final acceptance

- `mvn clean compile` passes.
- `mvn spring-boot:run` boots successfully (will fail if DB config missing — that's expected, we'll fix in MT2). Minimum: context should start building before complaining about DB. If you see Spring banner + "Started CatalogServiceApplication" OR "unable to connect to DB" error → MT1 is done. If you see "no main class found" or compile errors → not done.

---

## 👇 Spoilers below. Attempt the task above first. 👇

---

## 5. Progressive hints

### Hint tier 1 — direction only

- Maven treats the directory layout as a contract — `src/main/java/com/commerce/catalog/` is where every production `.java` file lives.
- `@SpringBootApplication` has to be in the TOP-LEVEL package of your code tree, else component scanning misses your beans.
- Your pom.xml is 95% identical to identity's — the smart move is to look at that file and change the three bits that differ.

### Hint tier 2 — specific APIs

- `pom.xml` structural anchors:
  - `<parent>` = `org.springframework.boot:spring-boot-starter-parent:3.3.5`, `<relativePath/>` empty.
  - Project `<groupId>` = `com.commerce`, `<artifactId>` = `product-service`.
  - `<properties>`: `<java.version>21</java.version>` + `<jjwt.version>0.13.0</jjwt.version>`.
- Main class annotations: single `@SpringBootApplication`. No `@EnableJpaRepositories`, no `@ComponentScan` — the composite annotation already does both.
- `SpringApplication.run(CatalogServiceApplication.class, args);` — one line in `main`.
- For the compiler plugin's Lombok annotation processor: use `${lombok.version}` — the property is set by Spring Boot's parent, don't define it yourself.

### Hint tier 3 — pseudocode skeleton

**`pom.xml`:**
```xml
<project ...>
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <!-- spring-boot-starter-parent 3.3.5 with empty relativePath -->
    </parent>
    <groupId>com.commerce</groupId>
    <artifactId>product-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <name>product-service</name>
    <description>Product catalog service for the Commerce platform</description>
    <properties>
        <java.version>21</java.version>
        <jjwt.version>0.13.0</jjwt.version>
    </properties>
    <dependencies>
        <!-- All 14 dependencies from the table in section 4.2 -->
    </dependencies>
    <build>
        <plugins>
            <!-- spring-boot-maven-plugin -->
            <!-- maven-compiler-plugin with annotationProcessorPaths for Lombok -->
        </plugins>
    </build>
</project>
```

**`CatalogServiceApplication.java`:**
```java
package com.commerce.catalog;

// imports

@SpringBootApplication
public class CatalogServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
}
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
    <artifactId>product-service</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <name>product-service</name>
    <description>Product catalog service for the Commerce platform</description>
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
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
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
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-configuration-processor</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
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

### `src/main/java/com/commerce/catalog/CatalogServiceApplication.java`
```java
package com.commerce.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CatalogServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
}
```

### `.gitignore`
```
target/
.idea/
*.iml
.vscode/
*.log
HELP.md
```

---

## 7. Line-by-line explanation

### `pom.xml`

**Parent block:**
```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.5</version>
    <relativePath/>
</parent>
```
Inherits Spring Boot's dependency management (BOM of version-pinned libraries) and plugin management. `3.3.5` fixes Jakarta EE 10, Jackson 2, Hibernate 6.5, Spring Security 6. Empty `<relativePath/>` tells Maven NOT to look for a parent on the filesystem — resolve from the central repo.

**Project coordinates:**
```xml
<groupId>com.commerce</groupId>
<artifactId>product-service</artifactId>
<version>0.0.1-SNAPSHOT</version>
```
Shared `com.commerce` groupId across all 6 microservices. Service-specific `artifactId`. `-SNAPSHOT` version = "under development, re-resolve on each build."

**Properties:**
```xml
<properties>
    <java.version>21</java.version>
    <jjwt.version>0.13.0</jjwt.version>
</properties>
```
- `java.version=21` → Spring Boot parent reads this and configures compiler to target Java 21 (records, pattern matching, text blocks).
- `jjwt.version` → single property for all three jjwt artifacts to prevent version drift. jjwt is NOT managed by Spring Boot's parent, so we pin ourselves.

**Starter dependencies — no `<version>`:**
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>
```
Parent manages versions. Hardcoding would defeat the parent and cause drift.

- `starter-web` → Spring MVC + embedded Tomcat + Jackson. One line = HTTP server.
- `starter-data-jpa` → Hibernate + Spring Data JPA abstractions.
- `starter-security` → Spring Security core + web filters.
- `starter-validation` → Hibernate Validator + Jakarta Bean Validation API.
- `starter-actuator` → `/actuator/*` endpoints (health, prometheus later).
- `starter-test` → JUnit 5 + Mockito + MockMvc; `<scope>test</scope>` = tests only.

**Lombok + configuration-processor (optional=true):**
```xml
<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <optional>true</optional>
</dependency>
```
`<optional>true</optional>` prevents propagation to downstream consumers. Lombok is a compile-time concern; downstream code sees generated methods, not annotations, so dependency has zero runtime value for them.

Same reasoning for `spring-boot-configuration-processor` — generates IDE metadata, nothing runtime.

**MySQL driver (runtime scope):**
```xml
<dependency>
    <groupId>com.mysql</groupId>
    <artifactId>mysql-connector-j</artifactId>
    <scope>runtime</scope>
</dependency>
```
Our code uses JPA/JDBC abstractions, never the driver class. `runtime` scope keeps it off the compile classpath — prevents accidental coupling to driver internals. Also note the `com.mysql` groupId (not the old `mysql:mysql-connector-java` from pre-8.0).

**Flyway:**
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
`flyway-core` = migration engine. `flyway-mysql` = MySQL dialect support (required separately as of Flyway 9+). Versions managed by Spring Boot parent.

**jjwt trio:**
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
3-artifact split:
- `api` — public types (`Jwts`, `Claims`, `JwtException`). Compile scope — our code imports these.
- `impl` — service-loaded implementations. Runtime scope prevents accidental imports of `io.jsonwebtoken.impl.*` internals.
- `jackson` — Jackson adapter for serialization. Runtime scope.

All three share `${jjwt.version}` so upgrades are a single change.

**Build plugins:**
```xml
<plugin>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-maven-plugin</artifactId>
</plugin>
```
Produces the executable fat jar; enables `mvn spring-boot:run`.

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
**Critical for Lombok to work.** On modern Maven, annotation processors MUST be registered under the compiler plugin — adding Lombok only as a dependency is insufficient. Without this block, `@Getter`/`@Builder` compile but generate nothing — classic silent no-op bug. `${lombok.version}` references the property set by Spring Boot's parent, so we don't define it ourselves.

### `CatalogServiceApplication.java`

```java
package com.commerce.catalog;
```
**Top-level package.** `@SpringBootApplication` scans this package AND all subpackages. Put this file in a sub-package, and your future `@Service` and `@RestController` beans won't be discovered → classic beginner trap.

```java
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
```
Only two imports needed. The composite `@SpringBootApplication` already includes `@Configuration`, `@EnableAutoConfiguration`, `@ComponentScan`.

```java
@SpringBootApplication
public class CatalogServiceApplication {
```
- `@SpringBootApplication` = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan`.
- Class name matches filename (Java rule).
- `public` because `main` must be callable externally.

```java
    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
```
- Standard Java entry point: `public static void main(String[] args)`.
- `SpringApplication.run(Class, String[])` boots the app:
  1. Creates `ApplicationContext`.
  2. Triggers auto-configuration.
  3. Starts embedded Tomcat (because `starter-web` is on classpath).
  4. Returns `ConfigurableApplicationContext` reference — we ignore it (don't need to interact with context from `main`).
- First argument = the main class. Spring uses it to figure out the base package for component scanning.
- Second argument = command-line args, forwarded to `SpringApplication` for `--spring.profiles.active=prod`-style overrides.

### `.gitignore`

Nothing special — standard Java/IntelliJ ignore list:
- `target/` — Maven build output, always regenerable.
- `.idea/`, `*.iml` — IntelliJ metadata.
- `.vscode/` — VS Code metadata.
- `*.log` — runtime logs.
- `HELP.md` — Spring Initializr's default generated readme (we won't have one, but defensive).

**Not here (yet):** `.env`, `keys/`, `application-local.properties` — we'll add as needed in later MTs.

---

## 8. Acceptance criteria

- [ ] Directory structure exists: `src/main/java/com/commerce/catalog/`, `src/main/resources/`, `src/test/java/com/commerce/catalog/`.
- [ ] `pom.xml` present at root with all 14 dependencies from section 4.2.
- [ ] `CatalogServiceApplication.java` at `src/main/java/com/commerce/catalog/CatalogServiceApplication.java` with `@SpringBootApplication` and `main`.
- [ ] `.gitignore` present with at minimum `target/` + IDE dirs.
- [ ] `mvn clean compile` passes.
- [ ] `mvn spring-boot:run` either boots successfully OR fails complaining about DB config (MT2 fixes DB). "No main class found" or compile errors = not done.

---

## 9. Verification

```bash
# From inside product-service/

# Structure check
find . -type d -not -path './target*' -not -path './.*' | sort
# Expected to include:
#   .
#   ./docs
#   ./docs/claude
#   ./docs/claude/notes
#   ./docs/claude/tutorials
#   ./src
#   ./src/main
#   ./src/main/java
#   ./src/main/java/com
#   ./src/main/java/com/commerce
#   ./src/main/java/com/commerce/catalog
#   ./src/main/resources
#   ./src/test
#   ./src/test/java
#   ./src/test/java/com/commerce
#   ./src/test/java/com/commerce/catalog

# Compile
mvn clean compile
# Expected tail: BUILD SUCCESS

# Dependency tree — spot check Spring Boot version
mvn dependency:tree | grep "org.springframework.boot:spring-boot:" | head -1
# Expected: version 3.3.5

# jjwt pin check — all three at 0.13.0
mvn dependency:tree | grep "io.jsonwebtoken"
# Expected: three lines, all with 0.13.0

# Boot attempt
mvn spring-boot:run
# Expected EITHER:
#   - Spring banner + "Started CatalogServiceApplication in X seconds"
#   - OR DB connection error like "Access denied for user..." / "Communications link failure"
# Both prove MT1 is correct. DB error = expected because MT2 configures DB.
# "No main class" or compile errors = NOT correct.
# Ctrl+C to stop.
```

---

## 10. Interview Q&A

**Q: Why don't you use Spring Initializr for a new service?**
**A:** For learning purposes, building from scratch forces me to understand the minimum viable Maven + Spring Boot setup. In production I'd use Initializr for speed, but I'd be able to debug any issue because I know what each line does. Initializr also tends to add dependencies you don't need, which is noise on your dependency tree.

**Q: What happens if `@SpringBootApplication` is in a sub-package instead of the top-level package?**
**A:** `@ComponentScan` (part of the composite annotation) defaults to scanning the class's own package and subpackages. If the main class is at `com.commerce.catalog.config.CatalogServiceApplication`, scanning starts from `com.commerce.catalog.config` and won't find beans under `com.commerce.catalog.product` or `com.commerce.catalog.security`. Beans silently fail to register, autowiring breaks, endpoints return 404. Classic "it compiled, why doesn't it work" bug.

**Q: Why `scope=runtime` on `mysql-connector-j`?**
**A:** Our code uses JPA and `DataSource` abstractions, never the driver class directly. Runtime scope keeps the driver on the runtime and test classpaths but off the compile classpath. This prevents accidental imports of driver-specific types, which would couple us to MySQL and break if we ever switched DBs. The driver is still loaded at runtime via the `DriverManager` service-loader mechanism.

**Q: Why do you need an explicit `annotationProcessorPaths` block for Lombok on modern Maven?**
**A:** Maven 3.8+ with the Java 21 toolchain changed how annotation processors are discovered. Previously, having Lombok on the compile classpath was sufficient. Now, processors must be explicitly listed under `maven-compiler-plugin`'s configuration. Without this block, Lombok's annotation processor silently doesn't run — `@Getter` compiles but generates no methods, leading to `NoSuchMethodError` at runtime. Pure footgun with no diagnostic signal.

**Q: What are the three annotations composed by `@SpringBootApplication`?**
**A:** `@Configuration` — this class defines beans. `@EnableAutoConfiguration` — Spring Boot scans the classpath and conditionally wires beans based on what's present (DataSource auto-config, embedded Tomcat auto-config, etc.). `@ComponentScan` — scans the class's package and subpackages for `@Component`-annotated classes. The composite is a convenience; you can replace it with the three explicitly if you need to customize any of them.

**Q: Why pin jjwt as a Maven property instead of inline on each dependency?**
**A:** jjwt publishes three artifacts (api, impl, jackson) that must share the same version — mixing them causes `NoClassDefFoundError` at runtime because internal class names change across minor versions. A single Maven property is one place to upgrade; inlining three versions invites drift.

**Q: What does `-SNAPSHOT` on the version mean?**
**A:** It marks the artifact as under development. Maven re-resolves SNAPSHOT dependencies from the remote repo on each build (configurable), unlike non-SNAPSHOT versions which are immutable in Maven Central. For a local service you're building, `-SNAPSHOT` is appropriate; when you cut a release, drop it.

---

## 11. Common pitfalls

1. **Main class in a sub-package** — component scanning starts from the wrong root; beans fail to register. Fix: main class in the top-level `com.commerce.catalog` package.
2. **Omitting `annotationProcessorPaths` for Lombok** — annotations compile but generate nothing; runtime `NoSuchMethodError`. Silent no-op with no diagnostic.
3. **Hardcoding `<version>` on Spring Boot starters** — breaks parent dependency management; version drift creeps in.
4. **Wrong directory layout** — Maven requires `src/main/java/`, `src/main/resources/` exactly. One typo and your sources are invisible.
5. **Package name doesn't match directory structure** — package `com.commerce.catalog` must live in `com/commerce/catalog/` directory. Mismatch = compile error "class is public, should be declared in a file named...".
6. **`com.commerce.catalog` package but the file is at `com.commerce.product`** — JVM uses the directory structure as the source of truth. Match them.
7. **Omitting `<relativePath/>`** on parent — Maven wastes time scanning the filesystem for a parent POM.
8. **Mixing jjwt versions across the 3 artifacts** — runtime failures from internal class renames.
9. **Using `com.fasterxml.jackson:jackson-databind` directly** — pulled in transitively by `starter-web`; direct dependency causes drift. Trust the starter.
10. **Writing the main class inside `src/main/resources/`** — classic muscle-memory slip; sources go in `src/main/java/`.

---

## 12. What NOT to memorize

- Exact XML schema URL for `<project xmlns="...">`.
- Exact artifact coordinates — IDE autocompletes from the registry.
- The compiler plugin's `annotationProcessorPaths` XML tree — copy-paste from any Lombok project.
- Which annotations compose `@SpringBootApplication` (if you can list two of three, you're fine; the third is Google-able).

**Memorize instead:**
- Maven's standard directory layout — must be reflex.
- Package = reverse-DNS of owning org.
- Main class in top-level package so component scanning works.
- `@SpringBootApplication` is a convenience composite.
- `SpringApplication.run(Class, args)` boots the app.
- `<optional>true</optional>` on Lombok prevents propagation to consumers.
- jjwt 3-artifact split and the need for synchronized versions.
- `annotationProcessorPaths` is critical for Lombok on modern Maven.

---

## 13. Related files

| File | Role in MT1 |
|---|---|
| `pom.xml` | Build config — the primary deliverable. |
| `src/main/java/com/commerce/catalog/CatalogServiceApplication.java` | Entry point + component-scan root. |
| `.gitignore` | Keeps `target/` + IDE files out of git. |
| `src/main/resources/` | Empty for now; MT2 adds `application.properties` here. |
| `src/test/java/com/commerce/catalog/` | Empty for now; tests arrive in Phase 4 (deferred). |

**MASTER_PLAN pointer:** mark MT1 complete in `../MASTER_PLAN.md` section 4, Phase 1, once `mvn clean compile` passes.

---

## 14. What's next

**MT2** — Config layering. We'll add `application.properties` + `application-dev.properties`, pick port 8082 (identity is 8081), wire DB connection, enable Flyway. After MT2, `mvn spring-boot:run` will boot cleanly without errors.
