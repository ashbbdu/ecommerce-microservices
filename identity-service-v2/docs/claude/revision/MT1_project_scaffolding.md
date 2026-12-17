# Identity-v2 MT1 — Project Scaffolding

> **Covers:** identity-service-v2 MT1 (pom.xml + IdentityServiceApplication + wrapper + smoke test).
> **Rebuild-specific:** this is a replay of catalog MT1 with different coordinates. Full concept depth already in catalog MT1 revision note — this note focuses on identity-v2 specifics.
> **Catalog reference:** [product-service/.../MT1_project_scaffolding.md](../../../../identity-service/docs_product/claude/revision/MT1_project_scaffolding.md) for full depth on `@SpringBootApplication` meta-annotation, package-placement trap, `SpringApplication.run()` bootstrap, Maven Wrapper.
> **Follow-up:** MT2 (config layering + port 8081).

---

## Coordinates (differences from catalog)

| | Catalog | Identity-v2 |
|---|---|---|
| Package root | `com.commerce.catalog` | `com.commerce.identity` |
| Main class | `CatalogServiceApplication` | `IdentityServiceApplication` |
| Group / Artifact | `com.commerce:product-service` | `com.commerce:identity-service-v2` |
| Port (MT2) | 8082 | 8081 |

**Everything else identical** to catalog MT1: Boot 3.3.5, Java 21, minimal deps (web + lombok + test), Maven wrapper.

---

## Concept recap (full depth: catalog MT1 note)

### 1. `@SpringBootApplication` = meta-annotation = 3 annotations rolled into one
- `@Configuration` — bean definition source
- `@EnableAutoConfiguration` — classpath scan + `@Conditional*` filter to wire default beans
- `@ComponentScan` — scan this class's package + sub-packages

### 2. Package-placement trap
Scan root = main class's package. Code in sibling packages (e.g., `com.commerce.other`) not scanned → `NoSuchBeanDefinitionException` at runtime.

### 3. `SpringApplication.run()` flow
8 steps: SpringApplication create → Environment prepare → Banner → ApplicationContext build (scan + auto-config + bean lifecycle) → Tomcat start → ApplicationReadyEvent → main thread exits (Tomcat non-daemon threads keep JVM alive) → shutdown hook on Ctrl-C.

### 4. Maven Wrapper
3 files (modern Maven): `.mvn/wrapper/maven-wrapper.properties`, `mvnw`, `mvnw.cmd`. Version-pins Maven for reproducible builds.

**For interview framings, bean lifecycle diagram, pitfalls — refer catalog MT1 note.**

---

## Identity-v2 artifactId rationale

### Why `identity-service-v2` (not `identity-service`)?

Maven coordinates `groupId:artifactId:version` must be unique in `~/.m2/repository/` cache.

- Original `identity-service` artifact already cached from Oct-Nov builds
- Same `com.commerce:identity-service:0.0.1-SNAPSHOT` for both → cache collision possible
- `identity-service-v2` → unique coordinates, zero friction, original stays buildable

**Interview framing:** *"Maven coordinates immutability important hai cache consistency ke liye. Rebuilds mein either version bump karo (`0.0.2-SNAPSHOT`) ya artifactId differentiate karo (`-v2` suffix). Cleanest when old artifact should remain intact for parallel reference."*

---

## File content

### pom.xml (minimal MT1 scope)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>
    </parent>

    <groupId>com.commerce</groupId>
    <artifactId>identity-service-v2</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <name>identity-service-v2</name>
    <description>Identity service (rebuild) for the Commerce platform</description>

    <properties>
        <java.version>21</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>

        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>

        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

### IdentityServiceApplication.java

```java
package com.commerce.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class IdentityServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
```

### IdentityServiceApplicationTests.java (smoke test)

```java
package com.commerce.identity;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class IdentityServiceApplicationTests {
    @Test
    void contextLoads() {
    }
}
```

---

## Lessons learned (process — not code)

### Folder naming friction

Initial create had typo: `identity-serivce-v2` (letters swapped). Caught via Project Structure dialog and Maven coordinates mismatch with intended docs references.

**Lesson:** file/folder names in Maven + Spring Boot world often repeat (artifactId, class name, directory name, `.iml` file, docs path) — single-source-of-truth principle. When renaming, verify:
- Directory name
- pom.xml `<artifactId>` + `<name>`
- `.iml` module file
- IntelliJ project name
- Docs references

**Interview framing:** *"Multi-level project naming consistency — folder, Maven artifactId, IDE module descriptor, docs references — all must align. Rename flow should propagate through all levels; often IntelliJ's refactor-rename handles most but artifact coordinates need manual edit."*

### IntelliJ Maven import

Fresh Maven project folder needs explicit import (either via `File → Open → pom.xml` or `Add as Maven Project` on right-click). Without import:
- `src/main/java` not marked as Sources Root (plain gray folder)
- "Create Java Class" option missing from `File → New`
- Dependencies not resolved
- `.iml` module file may still be created but inert

**Lesson:** open projects via `pom.xml` file (not folder root) — IntelliJ auto-imports Maven structure, marks source/test/resources roots, syncs dependencies.

---

## Done criteria recap

- [x] Correct folder: `identity-service-v2/` (NOT typo)
- [x] pom.xml with minimal deps + correct coordinates
- [x] IdentityServiceApplication with `@SpringBootApplication`
- [x] Smoke test with `@SpringBootTest`
- [x] Maven wrapper installed (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/`)
- [x] `./mvnw test` → BUILD SUCCESS, context loads
- [ ] `.gitignore` — missing, add before next commit (carry-forward to MT2)

---

## Source session

- Session date: 2026-11-28
- MT: identity-service-v2 MT1 (project scaffolding, rebuild)
- Files built: `identity-service-v2/pom.xml`, `src/main/java/com/commerce/identity/IdentityServiceApplication.java`, `src/test/java/com/commerce/identity/IdentityServiceApplicationTests.java`, Maven wrapper (3 files)
- Related MASTER_PLAN entry: Phase 1, MT1 ✅
- Reference: catalog MT1 revision note for full concept depth

---

## 🚀 Scaffolding reference — how to generate ANY new service (2026-12-17)

**Context:** When starting a new service (order-service, notification-service, chat-service), use one of these approaches to generate the project with wrapper + pinned Spring Boot version.

### Option A — Spring Initializr via curl (RECOMMENDED — 1 command)

Pins Spring Boot 3.3.5 exactly. Downloads zip with:
- ✅ Working Maven wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/`)
- ✅ Correct `pom.xml` with Spring Boot 3.3.5 parent + Java 21
- ✅ All requested dependencies declared
- ✅ `src/main/java/...` + `src/test/java/...` structure
- ✅ `.gitignore`
- ✅ Main application class
- ✅ Smoke test class

```bash
curl https://start.spring.io/starter.zip \
  -d bootVersion=3.3.5 \
  -d type=maven-project \
  -d language=java \
  -d javaVersion=21 \
  -d groupId=com.commerce \
  -d artifactId=SERVICE_NAME \
  -d name=SERVICE_NAME \
  -d packageName=com.commerce.SERVICE_PACKAGE \
  -d dependencies=COMMA_SEPARATED_DEP_IDS \
  -o /tmp/SERVICE_NAME.zip

# Extract to workspace
unzip /tmp/SERVICE_NAME.zip -d /path/to/ecommerce-microservice/
rm /tmp/SERVICE_NAME.zip

# Fix executable bit on mvnw (ZIP strips it on Mac/Linux)
cd /path/to/ecommerce-microservice/SERVICE_NAME
chmod +x mvnw

# Verify
./mvnw --version
```

### Common dependency IDs (comma-separated in `dependencies=...` param)

| ID | Purpose |
|---|---|
| `web` | Spring Web (REST) |
| `security` | Spring Security |
| `data-jpa` | Spring Data JPA + Hibernate |
| `flyway` | Flyway Migration |
| `mysql` | MySQL Driver |
| `lombok` | Lombok |
| `validation` | Bean Validation |
| `actuator` | Spring Boot Actuator |

### Example — order-service scaffolding

```bash
curl https://start.spring.io/starter.zip \
  -d bootVersion=3.3.5 \
  -d type=maven-project \
  -d language=java \
  -d javaVersion=21 \
  -d groupId=com.commerce \
  -d artifactId=order-service \
  -d name=order-service \
  -d packageName=com.commerce.order \
  -d dependencies=web,security,data-jpa,flyway,mysql,lombok,validation \
  -o /tmp/order-service.zip

unzip /tmp/order-service.zip -d /Users/ashishsrivastava/Documents/Personal/ecommerce-microservice/
rm /tmp/order-service.zip

cd /Users/ashishsrivastava/Documents/Personal/ecommerce-microservice/order-service
chmod +x mvnw
./mvnw --version
```

**Done in 30 seconds. Spring Boot 3.3.5 locked. Wrapper working.**

### Option B — Browser (manual UI)

1. Open `https://start.spring.io/#!type=maven-project&language=java&platformVersion=3.3.5&javaVersion=21`
   - **Critical:** `platformVersion=3.3.5` in URL pins Spring Boot version
   - UI dropdown may show newer versions by default; URL param overrides
2. Fill Group/Artifact/Name/Description/Package name
3. Add dependencies via ADD DEPENDENCIES button
4. Click GENERATE → download zip
5. Extract + `chmod +x mvnw`

### Option C — Manual folder creation + generate wrapper (fallback)

Only if you insist on manual approach (not recommended — more error-prone):

```bash
mkdir -p /path/to/ecommerce-microservice/SERVICE_NAME
cd /path/to/ecommerce-microservice/SERVICE_NAME

# Requires system Maven installed:
mvn wrapper:wrapper -Dmaven=3.9.12 -Dtype=only-script

chmod +x mvnw

# Then MANUALLY create:
# - pom.xml (with Spring Boot 3.3.5 parent)
# - src/main/java/com/commerce/SERVICE/MainApplication.java
# - src/main/resources/application.properties
# - src/test/java/com/commerce/SERVICE/MainApplicationTests.java
# - .gitignore
```

**Why discouraged:** 10+ files to create by hand, easy to miss something. Option A does all of this in 1 command.

### ⚠️ Common scaffolding mistakes (learned 2026-12-17)

1. **Overwriting existing service's pom.xml** — Happened during order-service scaffolding: accidentally wrote the new `pom.xml` into `product-service/pom.xml` location, destroying its deps. **Always verify `pwd` before file write operations.**

2. **Forgetting to `chmod +x mvnw`** — ZIP extraction on Mac/Linux strips executable bit. First `./mvnw` call fails with "Permission denied."

3. **Assuming Initializr can't pin old versions** — Initializr fully supports any released Spring Boot version via `bootVersion=X.Y.Z` param or URL fragment `platformVersion=X.Y.Z`. The UI default dropdown shows recent versions but backend accepts all.

4. **Copying wrapper from other service** — Technically works (wrapper files are generic) but risks copying wrong `pom.xml` alongside. Use Initializr for cleaner result.

5. **Missing permissions in git** — After `chmod +x mvnw`, run `git update-index --chmod=+x mvnw` before commit. Otherwise executable bit lost on fresh clones (especially Windows → Unix).

### Verify scaffolding worked

```bash
cd SERVICE_NAME
ls -la mvnw                       # -rwxr-xr-x (has 'x' = executable)
ls .mvn/wrapper/                  # maven-wrapper.properties
cat .mvn/wrapper/maven-wrapper.properties  # should show 3.9.12
./mvnw --version                  # Apache Maven 3.9.12 ...
./mvnw clean compile              # BUILD SUCCESS
```

### Interview talking point ⭐

> *"For scaffolding microservices, I use `curl` against `start.spring.io/starter.zip` with explicit `bootVersion=3.3.5` to pin the Spring Boot version — Spring Initializr's backend accepts any released version regardless of UI dropdown contents. This gives reproducible project templates across the team: same Maven wrapper version, same Spring Boot version, same Java version, same starter deps. One curl command replaces 10+ manual file creation steps and prevents subtle scaffold inconsistencies like different `maven-wrapper.properties` across services."*

### Reference — currently scaffolded services

| Service | Scaffold method | Spring Boot | Java |
|---|---|---|---|
| identity-service-v2 | Spring Initializr (UI) | 3.3.5 | 21 |
| product-service | Spring Initializr (UI) | 3.3.5 | 21 |
| order-service | curl Initializr (recommended) | 3.3.5 | 21 |
| notification-service | TBD — use curl approach | 3.3.5 | 21 |
| chat-service | TBD — use curl approach | 3.3.5 | 21 |
