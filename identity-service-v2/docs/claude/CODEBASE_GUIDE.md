# Identity-Service-v2 — Codebase Guide

> **Living document** — updated after each MT. For every file in the codebase: path, **why it was created**, which MT added it, and **line-by-line code explanation**.
>
> **Deep concept explanations** live in `revision/MT{N}_*.md` notes. This file focuses on code-level per-line intent.
>
> **Last updated:** 2026-11-30 (through MT15)

---

## How to use this file

- **Reading top-down:** understand project structure incrementally as it was built
- **Jumping to a file:** use Table of Contents
- **Appending new files:** per MT, add section at end + update TOC + update file tree
- **For deep "why" on concepts:** follow links to revision notes

---

## Table of Contents

1. [Project Overview](#project-overview)
2. [File Tree](#file-tree)
3. [Root Level](#root-level)
   - [`pom.xml`](#pomxml)
4. [Application Entry](#application-entry)
   - [`IdentityServiceApplication.java`](#identityserviceapplicationjava)
5. [`common/` package — cross-cutting infrastructure](#common-package)
   - [`BaseEntity.java`](#baseentityjava)
   - [`exception/BusinessException.java`](#businessexceptionjava)
   - [`exception/ResourceNotFoundException.java`](#resourcenotfoundexceptionjava)
   - [`exception/ResourceAlreadyExistsException.java`](#resourcealreadyexistsexceptionjava)
   - [`dto/response/ErrorResponse.java`](#errorresponsejava)
   - [`dto/response/PageResponse.java`](#pageresponsejava)
   - [`advice/GlobalExceptionHandler.java`](#globalexceptionhandlerjava)
6. [`config/` package — bean definitions](#config-package)
   - [`PasswordEncoderConfig.java`](#passwordencoderconfigjava)
   - [`JwtProperties.java`](#jwtpropertiesjava) **(MT14)**
7. [`user/` package — user feature slice](#user-package)
   - [`Role.java`](#rolejava)
   - [`UserEntity.java`](#userentityjava)
   - [`UserRepository.java`](#userrepositoryjava)
   - [`UserService.java`](#userservicejava)
   - [`UserServiceImpl.java`](#userserviceimpljava)
   - [`UserMapper.java`](#usermapperjava)
   - [`UserController.java`](#usercontrollerjava)
   - [`dto/request/CreateUserRequest.java`](#createuserrequestjava)
   - [`dto/response/UserResponse.java`](#userresponsejava)
8. [`security/` package — authentication + authorization](#security-package)
   - [`SecurityConfig.java`](#securityconfigjava)
   - [`CustomUserDetails.java`](#customuserdetailsjava)
   - [`CustomUserDetailsService.java`](#customuserdetailsservicejava)
   - [`AuthService.java`](#authservicejava) **(MT13)**
   - [`AuthServiceImpl.java`](#authserviceimpljava) **(MT13)**
   - [`AuthController.java`](#authcontrollerjava) **(MT13)**
   - [`dto/request/LoginRequest.java`](#loginrequestjava) **(MT13)**
   - [`dto/response/LoginResponse.java`](#loginresponsejava) **(MT13)**
   - [`jwt/JwtService.java`](#jwtservicejava) **(MT14)**
   - [`jwt/JwtAuthenticationFilter.java`](#jwtauthenticationfilterjava) **(MT15 + MT16a-k COMPLETE ✅)**
   - [`SecurityErrorResponseWriter.java`](#securityerrorresponsewriterjava) **(MT15)**
   - [`CustomAuthenticationEntryPoint.java`](#customauthenticationentrypointjava) **(MT17)**
   - [`CustomAccessDeniedHandler.java`](#customaccessdeniedhandlerjava) **(MT17)**
10. [Phase 5 Operability files](#phase-5--operability-files)
    - [`common/filter/CorrelationIdFilter.java`](#commonfiltercorrelationidfilterjava) **(MT23)**
    - [`resources/logback-spring.xml`](#resourceslogback-springxml) **(MT23)**
    - [`common/metrics/AuthMetrics.java`](#commonmetricsauthmetricsjava) **(MT24)**
    - [`config/OpenApiConfig.java`](#configopenapiconfigjava) **(MT25)**
11. [Resources](#resources)
   - [`application.properties`](#applicationproperties)
   - [`application-dev.properties`](#application-devproperties)
   - [`application-prod.properties`](#application-prodproperties)
   - [`db/migration/V1__create_users_table.sql`](#v1__create_users_tablesql)
10. [Tests](#tests)
    - [`IdentityServiceApplicationTests.java`](#identityserviceapplicationtestsjava)

---

## Project Overview

Identity service v2 — handles user registration, authentication, authorization for the e-commerce platform. Rebuild of original `identity-service/` at catalog-level teach depth. Stack: Spring Boot 3.3.5, Java 21, MySQL 8+, Flyway, Spring Security, JWT (coming MT14+), BCrypt.

**Port:** 8081
**DB:** `identity_v2` (MySQL)
**Base URL:** `/api/v1/*`

Build state (MT12): user registration flow complete. Login + JWT upcoming (MT13-18).

---

## File Tree

```
identity-service-v2/
├── pom.xml
├── mvnw, mvnw.cmd, .mvn/wrapper/*            [generated, Maven wrapper — not detailed here]
├── docs/claude/                               [documentation]
│   ├── MASTER_PLAN.md
│   ├── CODEBASE_GUIDE.md                      [this file]
│   └── revision/
│       ├── INDEX.md
│       └── MT1_*.md through MT12_*.md
└── src/
    ├── main/
    │   ├── java/com/commerce/identity/
    │   │   ├── IdentityServiceApplication.java
    │   │   ├── common/
    │   │   │   ├── BaseEntity.java
    │   │   │   ├── exception/
    │   │   │   │   ├── BusinessException.java
    │   │   │   │   ├── ResourceNotFoundException.java
    │   │   │   │   └── ResourceAlreadyExistsException.java
    │   │   │   ├── dto/
    │   │   │   │   └── response/
    │   │   │   │       ├── ErrorResponse.java                [+ correlationId field MT23]
    │   │   │   │       └── PageResponse.java
    │   │   │   ├── filter/
    │   │   │   │   └── CorrelationIdFilter.java              [MT23]
    │   │   │   ├── metrics/
    │   │   │   │   └── AuthMetrics.java                      [MT24]
    │   │   │   └── advice/
    │   │   │       └── GlobalExceptionHandler.java           [+ AccessDenied handler MT17; + AuthException handler MT25]
    │   │   ├── config/
    │   │   │   ├── PasswordEncoderConfig.java
    │   │   │   ├── JwtProperties.java                      [MT14]
    │   │   │   └── OpenApiConfig.java                      [MT25]
    │   │   ├── user/
    │   │   │   ├── Role.java
    │   │   │   ├── UserEntity.java
    │   │   │   ├── UserRepository.java
    │   │   │   ├── UserService.java
    │   │   │   ├── UserServiceImpl.java
    │   │   │   ├── UserMapper.java
    │   │   │   ├── UserController.java
    │   │   │   └── dto/
    │   │   │       ├── request/CreateUserRequest.java
    │   │   │       └── response/UserResponse.java
    │   │   └── security/
    │   │       ├── SecurityConfig.java
    │   │       ├── CustomUserDetails.java
    │   │       ├── CustomUserDetailsService.java
    │   │       ├── AuthService.java                       [MT13]
    │   │       ├── AuthServiceImpl.java                   [MT13 + MT14 wire]
    │   │       ├── AuthController.java                    [MT13]
    │   │       ├── dto/
    │   │       │   ├── request/LoginRequest.java          [MT13]
    │   │       │   └── response/LoginResponse.java        [MT13]
    │   │       ├── SecurityErrorResponseWriter.java       [MT15 + MT17 reuse]
    │   │       ├── CustomAuthenticationEntryPoint.java    [MT17]
    │   │       ├── CustomAccessDeniedHandler.java         [MT17]
    │   │       └── jwt/
    │   │           ├── JwtService.java                     [MT14]
    │   │           └── JwtAuthenticationFilter.java        [MT15 skeleton + MT16a-k COMPLETE ✅]
    │   └── resources/
    │       ├── application.properties                       [+ actuator MT24, springdoc MT25, configurable server.port/profile MT26]
    │       ├── application-dev.properties                   [+ warning header MT26]
    │       ├── application-prod.properties                  [REWRITTEN MT26 — env var placeholders + hardening]
    │       ├── logback-spring.xml                           [MT23]
    │       └── db/migration/
    │           └── V1__create_users_table.sql
    (project root)
    ├── .env                                                 [MT26 — git-ignored; local prod-mode secrets]
    ├── .env.example                                         [MT26 — committed template for required env vars]
    └── .gitignore                                           [+ .env patterns MT26]
    └── test/
        └── java/com/commerce/identity/
            └── IdentityServiceApplicationTests.java
```

---

## Root Level

### `pom.xml`

**Path:** `identity-service-v2/pom.xml`
**Created in:** MT1 | **Updated in:** MT3 (JPA + MySQL), MT4 (Flyway), MT5 (validation), MT9 (security starter), MT14 (jjwt + configuration-processor)
**Purpose:** Maven project descriptor. Defines parent (Spring Boot 3.3.5 BOM), Java version (21), dependencies, build plugins (Spring Boot plugin for fat-jar, Lombok annotation processing).

**Link to deep explanation:** [MT1 revision note](revision/MT1_project_scaffolding.md)

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0" ...>
    <modelVersion>4.0.0</modelVersion>

    <!-- Parent: Spring Boot's "BOM" (Bill of Materials). Inherits version management
         for all Spring + common libs. Enables dependency declarations without <version>. -->
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>    <!-- empty = resolve from Maven repo, not local parent pom -->
    </parent>

    <!-- Our project coordinates. "identity-service-v2" to avoid collision with original. -->
    <groupId>com.commerce</groupId>
    <artifactId>identity-service-v2</artifactId>
    <version>0.0.1-SNAPSHOT</version>

    <properties>
        <java.version>21</java.version>   <!-- Boot parent reads this → configures compiler --release 21 -->
    </properties>

    <dependencies>
        <!-- Web layer: brings Tomcat + Spring MVC + Jackson -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>

        <!-- JPA + Hibernate for persistence (added MT3) -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>

        <!-- MySQL driver. "runtime" scope = jar in fat-jar but NOT compile classpath
             (our code doesn't import com.mysql.cj.*; DriverManager loads via URL at runtime) -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>

        <!-- Flyway for versioned DB migrations (added MT4) -->
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <!-- MySQL-specific Flyway support — REQUIRED since Flyway 9+ for MySQL 8+ -->
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-mysql</artifactId>
        </dependency>

        <!-- Bean Validation (added MT5). Opt-in since Spring Boot 2.3+. Provides
             @NotBlank, @Email, @Size, ConstraintViolationException, etc. -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>

        <!-- Spring Security (added MT9). Brings BCryptPasswordEncoder + filter chain
             infrastructure. Side effect: auto-config locks all endpoints by default
             (fixed in MT11 with custom SecurityConfig). -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>

        <!-- Lombok: annotation processor for @Getter/@Setter/@Builder/@RequiredArgsConstructor.
             "optional=true" = not transitively exposed to downstream consumers. -->
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>

        <!-- Test scope: JUnit 5 + Mockito + AssertJ + Spring Test + Testcontainers hooks -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <!-- Spring Boot plugin: creates runnable fat-jar; enables "mvn spring-boot:run" -->
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <!-- Exclude Lombok from final jar (compile-time only, no runtime need) -->
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
            <!-- Compiler plugin: wires Lombok's annotation processor to run at compile time -->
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

---

## Application Entry

### `IdentityServiceApplication.java`

**Path:** `src/main/java/com/commerce/identity/IdentityServiceApplication.java`
**Created in:** MT1 | **Updated in:** MT3 (added `@EnableJpaAuditing`), MT14 (added `@EnableConfigurationProperties(JwtProperties.class)`)
**Purpose:** Spring Boot entry point. `main()` bootstraps the entire application context, starts embedded Tomcat, blocks on non-daemon threads until shutdown.

**Link:** [MT1 scaffolding](revision/MT1_project_scaffolding.md) · [MT3 JPA auditing](revision/MT3_base_entity_and_auditing.md)

```java
package com.commerce.identity;       // ← root scan package; all beans must live under com.commerce.identity.*

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;    // MT3: enables @CreatedDate/@LastModifiedDate auto-population

// Meta-annotation = @Configuration + @EnableAutoConfiguration + @ComponentScan
@SpringBootApplication
// Global switch: enables JPA auditing infrastructure (registers AuditingHandler bean).
// Pair with @EntityListeners(AuditingEntityListener.class) on entity (see BaseEntity).
@EnableJpaAuditing
public class IdentityServiceApplication {

    public static void main(String[] args) {
        // Bootstraps: Environment → ApplicationContext (component scan + auto-config + bean lifecycle)
        // → embedded Tomcat on port 8081 (per application.properties)
        // → ApplicationReadyEvent → main thread exits; Tomcat non-daemon threads keep JVM alive
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
```

---

## `common/` package

Cross-cutting infrastructure shared across feature slices (user, future: order, refresh). Includes base entity, exception hierarchy, response DTOs, central exception handler.

---

### `BaseEntity.java`

**Path:** `src/main/java/com/commerce/identity/common/BaseEntity.java`
**Created in:** MT3
**Purpose:** Abstract parent class providing `id` + auditing timestamps (`createdAt`/`updatedAt`). Every entity in the system extends this → DRY. Not a table itself (`@MappedSuperclass`).

**Link:** [MT3 BaseEntity + auditing](revision/MT3_base_entity_and_auditing.md)

```java
package com.commerce.identity.common;

import jakarta.persistence.*;    // Spring Boot 3.x uses jakarta.* (not javax.*)
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;              // Spring Data auditing (NOT Hibernate's @CreationTimestamp)
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;     // UTC-implicit timestamp — microservices standard

@Getter                                                              // auto-generate id/createdAt/updatedAt getters
@MappedSuperclass                                                    // NOT an entity itself; fields copied into child entities
@EntityListeners(AuditingEntityListener.class)                       // per-entity hook; works with @EnableJpaAuditing in main class
public abstract class BaseEntity {                                   // abstract → can't instantiate directly; only child entities

    @Id                                                              // JPA primary key marker (mandatory)
    @GeneratedValue(strategy = GenerationType.IDENTITY)              // MySQL auto-increment column
    private Long id;

    @CreatedDate                                                     // Spring Data: populated at INSERT
    @Column(name = "created_at", nullable = false, updatable = false) // updatable=false → Hibernate never includes in UPDATE
    private Instant createdAt;

    @LastModifiedDate                                                // Spring Data: populated at INSERT + every UPDATE
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
```

---

### `BusinessException.java`

**Path:** `src/main/java/com/commerce/identity/common/exception/BusinessException.java`
**Created in:** MT5
**Purpose:** Abstract parent for ALL domain/business exceptions. Can't be thrown directly (abstract) — forces specific subclass selection. Enables type-safe handler mapping in GlobalExceptionHandler + cross-cutting pivot for business-error metrics/logging.

**Link:** [MT5 common layer](revision/MT5_common_layer.md)

```java
package com.commerce.identity.common.exception;

// abstract → prevents direct instantiation (throw new BusinessException(...) = compile error)
// extends RuntimeException → unchecked (doesn't pollute method signatures with 'throws')
public abstract class BusinessException extends RuntimeException {

    // Single message constructor — YAGNI. Add (message, cause) overload only when needed.
    public BusinessException(String message) {
        super(message);         // passes to RuntimeException which stores it for getMessage()
    }
}
```

---

### `ResourceNotFoundException.java`

**Path:** `src/main/java/com/commerce/identity/common/exception/ResourceNotFoundException.java`
**Created in:** MT5
**Purpose:** Signals "entity not found in DB" → maps to HTTP 404. Thrown by service layer when `findById(...).orElseThrow(...)` fails.

```java
package com.commerce.identity.common.exception;

// Concrete (not abstract) — instantiable; extends BusinessException for semantic grouping
public class ResourceNotFoundException extends BusinessException {
    public ResourceNotFoundException(String message) {
        super(message);         // "Product not found with id: 42"
    }
}
```

---

### `ResourceAlreadyExistsException.java`

**Path:** `src/main/java/com/commerce/identity/common/exception/ResourceAlreadyExistsException.java`
**Created in:** MT5
**Purpose:** Signals "duplicate entity creation attempted" → maps to HTTP 409 Conflict. Thrown by service layer when business uniqueness rule violated (e.g., `existsByEmail` check).

```java
package com.commerce.identity.common.exception;

public class ResourceAlreadyExistsException extends BusinessException {
    public ResourceAlreadyExistsException(String message) {
        super(message);         // "User with email ash@x.com already exists"
    }
}
```

---

### `ErrorResponse.java`

**Path:** `src/main/java/com/commerce/identity/common/dto/response/ErrorResponse.java`
**Created in:** MT5
**Purpose:** Consistent JSON shape returned for ALL error responses. Record (immutable, boilerplate-free). Two static factory methods for simple vs validation-error cases.

**Link:** [MT5 common layer](revision/MT5_common_layer.md)

```java
package com.commerce.identity.common.dto.response;

import java.time.Instant;
import java.util.Map;

// Java record: immutable, auto-generates constructor + accessors + equals + hashCode + toString
public record ErrorResponse(
    Instant timestamp,                         // when error occurred (correlate with logs)
    int status,                                // HTTP status code (machine-readable)
    String error,                              // HTTP reason phrase (human-readable, e.g., "Not Found")
    String message,                            // specific actionable message
    String path,                               // which URI failed (debugging context)
    Map<String, String> fieldErrors            // nullable; only for validation errors (field name → error)
) {
    // Factory for simple errors (4-arg): fieldErrors defaults to null
    // "of" naming = Bloch's convention for "create from raw values"
    public static ErrorResponse of(int status, String error, String message, String path) {
        return new ErrorResponse(Instant.now(), status, error, message, path, null);
    }

    // Overload for validation errors (6-arg): includes fieldErrors
    public static ErrorResponse of(int status, String error, String message, String path,
                                   Map<String, String> fieldErrors) {
        return new ErrorResponse(Instant.now(), status, error, message, path, fieldErrors);
    }
}
```

---

### `PageResponse.java`

**Path:** `src/main/java/com/commerce/identity/common/dto/response/PageResponse.java`
**Created in:** MT5
**Purpose:** Generic wrapper for paginated responses. Replaces Spring's native `Page<T>` JSON (which leaks `pageable` internals + redundant fields). 7 flat fields, version-stable API contract.

**Link:** [MT5 common layer](revision/MT5_common_layer.md)

```java
package com.commerce.identity.common.dto.response;

import org.springframework.data.domain.Page;
import java.util.List;

// Generic record <T> — reusable for any entity (PageResponse<UserResponse>, PageResponse<OrderResponse>, etc.)
public record PageResponse<T>(
    List<T> content,                           // items on current page
    int page,                                  // 0-indexed current page number
    int size,                                  // items per page
    long totalElements,                        // LONG for 2B+ row safety
    int totalPages,
    boolean hasNext,                           // for frontend pagination buttons
    boolean hasPrevious
) {
    // Static factory to convert Spring's Page → our PageResponse
    // "from" naming = Bloch's convention for "convert from existing object" (vs "of" for raw values)
    // <T> declares method-level generic; compiler infers from Page<T> input
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
            page.getContent(),
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),
            page.getTotalPages(),
            page.hasNext(),
            page.hasPrevious()
        );
    }
}
```

---

### `GlobalExceptionHandler.java`

**Path:** `src/main/java/com/commerce/identity/common/advice/GlobalExceptionHandler.java`
**Created in:** MT5 | **Updated in:** MT17 (added `handleAccessDenied` for `AccessDeniedException`)
**Purpose:** Centralized exception → HTTP response conversion. Prevents 200+ try-catch blocks across controllers. 7 handlers now: ResourceNotFound (404) + ResourceAlreadyExists (409) + MethodArgumentNotValid (400) + ConstraintViolation (400) + MethodArgumentTypeMismatch (400) + **AccessDeniedException (403 — MT17)** + Exception catch-all (500).

**Why MT17 added AccessDeniedException handler here (not just rely on CustomAccessDeniedHandler):** Spring Security 6 dual-authz architecture. `@PreAuthorize` denial throws `AuthorizationDeniedException` via AOP proxy AFTER filter chain — bubbles past `ExceptionTranslationFilter` → `CustomAccessDeniedHandler` NEVER fires for method-level denials. Must be caught in `@RestControllerAdvice` instead (lives in DispatcherServlet's error-resolution chain). `AuthorizationDeniedException extends AccessDeniedException` → parent-class catch works for both method-level and URL-level denials. **CRITICAL IMPORT:** use `org.springframework.security.access.AccessDeniedException`, NOT `java.nio.file.AccessDeniedException` (filesystem errors — IDE auto-import trap).

**Link:** [MT5 common layer](revision/MT5_common_layer.md)

```java
package com.commerce.identity.common.advice;

import com.commerce.identity.common.dto.response.ErrorResponse;
import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.common.exception.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice            // @ControllerAdvice + @ResponseBody → cross-cutting handlers, auto JSON
@Slf4j                           // Lombok: auto-generates private static final Logger log
public class GlobalExceptionHandler {

    // Handler 1: entity not found → 404
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFoundException(
            ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Resource not found : {}", ex.getMessage());    // WARN level — expected user error
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
            ErrorResponse.of(HttpStatus.NOT_FOUND.value(), HttpStatus.NOT_FOUND.getReasonPhrase(),
                             ex.getMessage(), request.getRequestURI()));
    }

    // Handler 2: duplicate creation → 409 Conflict
    @ExceptionHandler(ResourceAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleResourceAlreadyExistsException(
            ResourceAlreadyExistsException ex, HttpServletRequest request) {
        log.warn("Resource already exists: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(
            ErrorResponse.of(HttpStatus.CONFLICT.value(), HttpStatus.CONFLICT.getReasonPhrase(),
                             ex.getMessage(), request.getRequestURI()));
    }

    // Handler 3: @Valid @RequestBody DTO validation failure → 400 with fieldErrors
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValidException(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        // Extract field-level errors into Map<fieldName, errorMessage>
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
            .collect(Collectors.toMap(
                FieldError::getField,
                fe -> fe.getDefaultMessage() == null ? "invalid" : fe.getDefaultMessage(),
                (a, b) -> a                                       // on duplicate field keys, keep first
            ));
        log.warn("Validation failed: {}", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ErrorResponse.of(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(),
                             "Validation failed", request.getRequestURI(), fieldErrors));
    }

    // Handler 4: @Validated param constraint failure → 400 with fieldErrors
    // DIFFERENT exception type from Handler 3 (different Spring code path, same target response)
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolationException(
            ConstraintViolationException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = ex.getConstraintViolations().stream()
            .collect(Collectors.toMap(
                v -> v.getPropertyPath().toString(),
                ConstraintViolation::getMessage,
                (a, b) -> a
            ));
        log.warn("Constraint violation: {}", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ErrorResponse.of(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(),
                             "Validation failed", request.getRequestURI(), fieldErrors));
    }

    // Handler 5: URL type conversion failure (e.g., /users/abc for Long id) → 400 with clean message
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String message = "Invalid value for parameter '" + ex.getName() + "'";
        log.warn("Type mismatch: {}", message);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ErrorResponse.of(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(),
                             message, request.getRequestURI()));
    }

    // Handler 6: safety net — catches ALL unhandled exceptions
    // MUST be LAST (resolution order: most-specific wins)
    // Not catching Throwable (would catch Error like OOM — let JVM handle)
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception at {}", request.getRequestURI(), ex);    // ERROR + full stack
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
            ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                             HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                             "An unexpected error occurred",    // ← GENERIC; never leak ex.getMessage() (security)
                             request.getRequestURI()));
    }
}
```

---

## `config/` package

Bean definitions for cross-cutting concerns (security, caching, etc.) — NOT tied to any feature slice.

---

### `PasswordEncoderConfig.java`

**Path:** `src/main/java/com/commerce/identity/config/PasswordEncoderConfig.java`
**Created in:** MT9
**Purpose:** Defines `PasswordEncoder` bean (BCrypt implementation) used by UserServiceImpl to hash passwords. Separated from main class for clean scaling.

**Link:** [MT9 service + mapper + BCrypt](revision/MT9_service_and_mapper.md)

```java
package com.commerce.identity.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration            // marks class as bean definition source
public class PasswordEncoderConfig {

    @Bean                 // method return registered as Spring bean (name = "passwordEncoder" from method name)
    // Return type = interface (PasswordEncoder), NOT impl (BCryptPasswordEncoder)
    // → Dependency Inversion Principle: callers depend on abstraction
    // → Future upgrade (Argon2PasswordEncoder) = zero caller changes
    public PasswordEncoder passwordEncoder() {
        // Default cost factor = 10 (2^10 = 1024 iterations, ~100ms per hash)
        // Adjustable to 12 if security policy demands; balance against login UX
        return new BCryptPasswordEncoder();
    }
}
```

---

## `user/` package

Feature slice — all user-related code (entity, repo, DTOs, service, mapper, controller) in one package. Enables package-private visibility, easy future extraction to microservice.

---

### `Role.java`

**Path:** `src/main/java/com/commerce/identity/user/Role.java`
**Created in:** MT6
**Purpose:** Type-safe enum for user roles. Stored in DB as STRING (via `@Enumerated(EnumType.STRING)`) — refactor-safe against reordering.

**Link:** [MT6 UserEntity + Role](revision/MT6_user_entity.md)

```java
package com.commerce.identity.user;

// enum provides compile-time type safety (vs magic strings "ADMIN"/"USER")
// Declaration order irrelevant because stored as STRING (not ORDINAL position)
public enum Role {
    ADMIN,
    USER
}
```

---

### `UserEntity.java`

**Path:** `src/main/java/com/commerce/identity/user/UserEntity.java`
**Created in:** MT6
**Purpose:** JPA entity mapping to `users` table (created by Flyway V1 migration). Inherits id + audit timestamps from BaseEntity.

**Link:** [MT6 UserEntity + Role](revision/MT6_user_entity.md)

```java
package com.commerce.identity.user;

import com.commerce.identity.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity                                                   // JPA marker: this class maps to a DB table
@Table(name = "users")                                    // explicit table name (matches Flyway V1)
@Getter                                                   // auto-generate getters for all fields (inherits id/createdAt/updatedAt from BaseEntity)
@NoArgsConstructor(access = AccessLevel.PROTECTED)        // JPA requires no-args; PROTECTED prevents random `new UserEntity()` leaking invalid state
@AllArgsConstructor(access = AccessLevel.PRIVATE)         // for @Builder internal use; PRIVATE forces construction via builder
@Builder                                                  // fluent construction: UserEntity.builder().email(...).build()
public class UserEntity extends BaseEntity {              // inherits Long id, Instant createdAt/updatedAt + auditing hooks

    @Column(name = "email", nullable = false, length = 100, unique = true)
    private String email;                                 // login identifier; UNIQUE constraint enforces one-account-per-email

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;                          // BCrypt hash (60 chars); 255 = buffer for future Argon2 upgrade
                                                          // Field name "passwordHash" (NOT "password") self-documents

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;                             // separate first/last for i18n friendliness

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Enumerated(EnumType.STRING)                          // CRITICAL: store as 'ADMIN'/'USER' string, NOT 0/1 INT
    @Column(name = "role", nullable = false, length = 20) // Default EnumType.ORDINAL = anti-pattern (enum reorder corrupts data)
    private Role role;

    @Setter                                               // field-level setter ONLY on `enabled` (selective mutability for admin-approval toggle)
    @Column(name = "enabled", nullable = false)
    private boolean enabled;                              // primitive boolean (never null; DB default FALSE)
}
```

---

### `UserRepository.java`

**Path:** `src/main/java/com/commerce/identity/user/UserRepository.java`
**Created in:** MT7
**Purpose:** Spring Data JPA repository for UserEntity. Interface-only; Spring generates proxy backed by `SimpleJpaRepository` at runtime. 2 custom derived queries added.

**Link:** [MT7 UserRepository](revision/MT7_user_repository.md)

```java
package com.commerce.identity.user;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

// Interface (not class). Spring Data generates runtime proxy implementing all methods.
// Extends JpaRepository → inherits save/findById/findAll/deleteById/count/etc. FREE
// <UserEntity, Long>: entity type + ID type (matches BaseEntity.id = Long)
// No @Repository annotation needed — Spring Data auto-detects JpaRepository sub-interfaces
public interface UserRepository extends JpaRepository<UserEntity, Long> {

    // Derived query: Spring Data parses method name → generates JPQL
    // "SELECT u FROM UserEntity u WHERE u.email = ?1"
    // Returns Optional for null-safe lookups (industry convention since Java 8)
    Optional<UserEntity> findByEmail(String email);

    // Short-circuit existence check
    // Generates optimal: SELECT 1 FROM users WHERE email = ? LIMIT 1
    // vs findByEmail(email).isPresent() = full entity fetch (wasteful)
    // vs countByEmail(email) > 0 = scans all matches (wasteful)
    boolean existsByEmail(String email);
}
```

---

### `UserService.java`

**Path:** `src/main/java/com/commerce/identity/user/UserService.java`
**Created in:** MT9 | **Updated in:** MT18 (added `approve(Long id)`)
**Purpose:** Service interface — business logic contract. Interface/impl separation enables testability + mockability. MT9 minimal (just register); MT18 added `approve(Long id)` for admin approval workflow. `/me` logic lives in AuthService (session-scoped).

**Link:** [MT9 service + mapper](revision/MT9_service_and_mapper.md)

```java
package com.commerce.identity.user;

import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;

// public on interface methods IMPLICIT — Spring/Java compiler enforces regardless of keyword
public interface UserService {
    // Register a new user: validates uniqueness, BCrypt-hashes password, persists, returns safe DTO
    UserResponse register(CreateUserRequest request);
}
```

---

### `UserServiceImpl.java`

**Path:** `src/main/java/com/commerce/identity/user/UserServiceImpl.java`
**Created in:** MT9
**Purpose:** Business logic implementation — orchestrates duplicate check + password hashing + persistence. Service layer = where business rules live.

**Link:** [MT9 service + mapper + BCrypt](revision/MT9_service_and_mapper.md)

```java
package com.commerce.identity.user;

import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service                       // Spring stereotype (specialized @Component for business layer)
@RequiredArgsConstructor       // Lombok: constructor for all `final` fields → constructor injection pattern
@Transactional                 // class-level: all methods wrapped in DB transaction (atomic commits/rollbacks)
public class UserServiceImpl implements UserService {

    // `final` + constructor injection: immutable, testable, fail-fast circular-dep detection
    // Inject PasswordEncoder INTERFACE (not BCryptPasswordEncoder concrete) — Dependency Inversion
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public UserResponse register(CreateUserRequest request) {
        // Business rule: no duplicate emails
        // existsByEmail = optimal short-circuit (vs findByEmail.isPresent)
        if (userRepository.existsByEmail(request.email())) {
            // Domain-specific exception → GlobalExceptionHandler translates to 409 Conflict
            // Race condition exists between check and save; DB UNIQUE constraint = final defense
            throw new ResourceAlreadyExistsException(
                "User with email : " + request.email() + " already exists !");
        }

        // CRITICAL: hash BEFORE save (plain password never hits DB)
        // BCrypt output: $2a$10$... (60 chars; cost 10 = 2^10 iterations)
        String hashedPassword = passwordEncoder.encode(request.password());

        // Mapper combines request + hashedPassword → entity
        // (Request has plain `password`; entity has `passwordHash` — mapper bridges)
        UserEntity user = userMapper.toEntity(request, hashedPassword);

        // JPA: transient entity (id=null) → persist (INSERT)
        // Returns managed entity with id auto-assigned by DB
        UserEntity savedUser = userRepository.save(user);

        // Convert entity → safe outbound DTO (NO passwordHash in response)
        return userMapper.toResponse(savedUser);
    }
}
```

---

### `UserMapper.java`

**Path:** `src/main/java/com/commerce/identity/user/UserMapper.java`
**Created in:** MT9 | **Updated in:** MT13 (added `toLoginResponse` method)
**Purpose:** Entity ↔ DTO conversion. Separate from service to keep business logic clean. `@Component` bean (not static utility) for testability + composability. MT13 added `toLoginResponse(accessToken, user)` reusing existing `toResponse`.

**Link:** [MT9 service + mapper](revision/MT9_service_and_mapper.md)

```java
package com.commerce.identity.user;

import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import org.springframework.stereotype.Component;

@Component    // Spring bean (NOT static utility) → DI-injectable, mockable in tests
public class UserMapper {

    // TAKES 2 PARAMS: request (plain password) + hashedPassword (from service)
    // Separation of concerns: service knows business rules + BCrypt; mapper only converts
    public UserEntity toEntity(CreateUserRequest request, String hashedPassword) {
        return UserEntity.builder()                      // fluent construction via @Builder
            .email(request.email())                       // record accessor: .email() (NOT .getEmail())
            .passwordHash(hashedPassword)                 // use hashed value, NOT raw password
            .firstName(request.firstName())
            .lastName(request.lastName())
            .role(Role.USER)                              // default: new registrations = USER (admin promotion = separate flow)
            .enabled(false)                               // default: admin-approval pattern (DB schema also DEFAULT FALSE)
            .build();
    }

    // Convert entity → response DTO (safe shape, no passwordHash)
    public UserResponse toResponse(UserEntity entity) {
        return new UserResponse(                          // record canonical constructor (all-args)
            entity.getId(),                               // Lombok @Getter: entity.getId()
            entity.getEmail(),
            entity.getFirstName(),
            entity.getLastName(),
            entity.getRole(),
            entity.isEnabled(),                           // primitive boolean → "is" prefix (not "get")
            entity.getCreatedAt(),                        // from BaseEntity
            entity.getUpdatedAt()
        );
    }

    // MT13: convert accessToken + user → LoginResponse
    // Reuses toResponse(entity) for user DTO — DRY
    // accessToken is placeholder in MT13; MT14 wires real JWT via jwtService.issueToken(userDetails)
    public LoginResponse toLoginResponse(String accessToken, UserEntity entity) {
        return new LoginResponse(
            accessToken,
            toResponse(entity)
        );
    }
}
```

---

### `UserController.java`

**Path:** `src/main/java/com/commerce/identity/user/UserController.java`
**Created in:** MT10 | **Updated in:** MT11 (Location URL fix: fromCurrentRequest → fromCurrentContextPath)
**Purpose:** REST endpoint for user registration. HTTP boundary — accepts CreateUserRequest, delegates to UserService, returns 201 Created with Location header.

**Link:** [MT10 UserController](revision/MT10_user_controller.md) · [MT11 SecurityConfig](revision/MT11_security_config_minimal.md)

```java
package com.commerce.identity.user;

import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import java.net.URI;

@RestController                              // @Controller + @ResponseBody (auto JSON return)
@RequestMapping("/api/v1/users")              // base path: versioned + resource-named
@RequiredArgsConstructor                      // Lombok constructor injection for final fields
public class UserController {

    // Inject SERVICE INTERFACE (not UserServiceImpl concrete) → Dependency Inversion
    private final UserService userService;

    @PostMapping(path = "/register")          // final URL: POST /api/v1/users/register
                                              // Domain-specific "ritual" suffix tolerated (vs pure REST POST /users)
    public ResponseEntity<UserResponse> register(
            @Valid @RequestBody CreateUserRequest request) {    // @Valid triggers Bean Validation; @RequestBody deserializes JSON
        // Service does: dedup check → hash password → persist → return safe DTO
        UserResponse response = userService.register(request);

        // Build Location header pointing to NEW user resource
        // fromCurrentContextPath() = "/" (base URL only; safer for verb-suffix endpoints)
        // .path("/api/v1/users/{id}") = explicit resource path
        // → Location: /api/v1/users/5 (clean)
        URI location = ServletUriComponentsBuilder
            .fromCurrentContextPath()
            .path("/api/v1/users/{id}")
            .buildAndExpand(response.id())    // record accessor
            .toUri();

        // 201 Created + Location header + response body (RFC 7231 compliant)
        return ResponseEntity.created(location).body(response);
    }
}
```

---

### `CreateUserRequest.java`

**Path:** `src/main/java/com/commerce/identity/user/dto/request/CreateUserRequest.java`
**Created in:** MT8
**Purpose:** Inbound DTO for registration. Record (immutable). Validation annotations enforce input quality. `toString()` override CRITICAL for preventing password leak in logs.

**Link:** [MT8 DTOs](revision/MT8_dtos_request_response.md)

```java
package com.commerce.identity.user.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
    @Email(message = "Please enter a valid email")              // format check (not RFC-strict; regex-based)
    @Size(max = 100, message = "Email must not exceed 100 characters")  // matches DB VARCHAR(100)
    @NotBlank(message = "Email is a required field")            // rejects null, empty, whitespace-only
    String email,

    @NotBlank(message = "Password is a required field")
    @Size(min = 8, max = 255, message = "Password must be between 8 and 100 characters")
    // NOTE: max=255 vs message "100" mismatch — carry-forward from MT8
    // BCrypt gotcha: input >72 bytes silently truncated; max=100 safer
    String password,

    @NotBlank(message = "First Name is a required field")
    @Size(max = 100, message = "First Name must not exceed 100 characters")
    String firstName,

    @NotBlank(message = "Last Name is a required field")
    @Size(max = 100, message = "Last Name must not exceed 100 characters")
    String lastName
) {
    // CRITICAL: override default record toString() which would include ALL fields (password leaked)
    // Logs are highest-leakage surface — 1 log.debug(request) = plaintext password forever in logs
    // OWASP A09:2021 — Security Logging and Monitoring Failures
    @Override
    public String toString() {
        return "CreateUserRequest[email=" + email + ", firstName=" + firstName
                + ", lastName=" + lastName + "]";    // NO password field
    }
}
```

---

### `UserResponse.java`

**Path:** `src/main/java/com/commerce/identity/user/dto/response/UserResponse.java`
**Created in:** MT8
**Purpose:** Outbound DTO for user data. 8 fields; NO passwordHash (never expose, even hashed). Record (immutable). No validation annotations (server data trusted).

**Link:** [MT8 DTOs](revision/MT8_dtos_request_response.md)

```java
package com.commerce.identity.user.dto.response;

import com.commerce.identity.user.Role;
import java.time.Instant;

// 8 fields safe to expose
// NO passwordHash field — hash exposure enables offline rainbow-table attacks
// Default toString() OK (no secrets)
public record UserResponse(
    Long id,                     // server-assigned
    String email,
    String firstName,
    String lastName,
    Role role,                   // enum directly (Jackson serializes as "ADMIN"/"USER" string)
    boolean enabled,             // primitive boolean (clean JSON, no null)
    Instant createdAt,           // audit info (useful for clients: "Account created on...")
    Instant updatedAt
) {}
```

---

## `security/` package

Authentication + authorization infrastructure. Spring Security integration lives here (not in `user/` feature slice — cross-cutting).

---

### `SecurityConfig.java`

**Path:** `src/main/java/com/commerce/identity/security/SecurityConfig.java`
**Created in:** MT11 | **Updated in:** MT13 (added `AuthenticationManager` bean + `/api/v1/auth/**` permit), MT15 (added `@RequiredArgsConstructor` + 3 injections for filter construction + `addFilterBefore` wiring)
**Purpose:** Replaces Spring Security's default auto-config. Defines filter chain: disables browser defaults, enables stateless REST patterns, permits public register + auth endpoints. Exposes `AuthenticationManager` bean for login flow (MT13).

**Link:** [MT11 SecurityConfig](revision/MT11_security_config_minimal.md)

```java
package com.commerce.identity.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@EnableWebSecurity        // activates Spring Security web infrastructure (explicit; best practice)
@Configuration            // bean definition source
public class SecurityConfig {

    // SecurityFilterChain bean — modern Spring Security 6 pattern (NOT deprecated WebSecurityConfigurerAdapter)
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
            // Disable HTTP Basic auth (base64 credentials in every request = anti-pattern for REST)
            .httpBasic(AbstractHttpConfigurer::disable)

            // Disable CSRF (designed for session-based browser apps; REST stateless APIs don't need it)
            // Enabled → every POST/PUT/DELETE returns 403 "Invalid CSRF Token"
            .csrf(AbstractHttpConfigurer::disable)

            // STATELESS sessions: no HttpSession creation, no session cookie
            // JWT self-contained → each request auth'd independently → horizontal scaling friendly
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            // Disable form login (HTML /login page) — REST returns JSON, not HTML
            .formLogin(AbstractHttpConfigurer::disable)

            // URL authorization: specific rules FIRST, catch-all LAST (evaluation order matters)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/users/register",
                    "/api/v1/auth/**",              // MT13: covers login (and future MT28 refresh)
                    "/actuator/health"
                ).permitAll()
                .anyRequest().authenticated()
            )
            .build();
    }

    // MT13: expose AuthenticationManager bean (removed from auto-exposure in Spring Security 5.7+)
    // AuthenticationConfiguration auto-wires UserDetailsService + PasswordEncoder + custom
    // AuthenticationProvider beans into the manager.
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration)
            throws Exception {
        return configuration.getAuthenticationManager();
    }
}
```

---

### `CustomUserDetails.java`

**Path:** `src/main/java/com/commerce/identity/security/CustomUserDetails.java`
**Created in:** MT12
**Purpose:** Adapter wrapping UserEntity to implement Spring Security's `UserDetails` interface. Bridges our domain to Spring Security's expected shape. Not a bean (per-login instance).

**Link:** [MT12 CustomUserDetails](revision/MT12_custom_user_details.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.user.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.util.Collection;
import java.util.List;

@RequiredArgsConstructor                              // Lombok: constructor for `final UserEntity user`
// NOT @Component — per-login instance (new one each loadUserByUsername call); not singleton
public class CustomUserDetails implements UserDetails {

    private final UserEntity user;                    // wraps our domain entity

    // Custom method (NOT in UserDetails interface) — exposes entity for MT18 /me profile endpoint
    // Avoids extra DB lookup when controller needs full user data from principal
    public UserEntity getUser() {
        return user;
    }

    // Spring Security asks for authorities (roles + permissions)
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (user.getRole() == null) return List.of();
        // CRITICAL: "ROLE_" prefix is Spring Security convention
        // @PreAuthorize("hasRole('ADMIN')") internally checks for "ROLE_ADMIN"
        // Missing prefix → hasRole() silently fails → 403 Forbidden (classic debugging trap)
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    @Override
    public String getPassword() {
        return user.getPasswordHash();                // hash — Spring Security BCrypt-compares with login input
    }

    @Override
    public String getUsername() {
        return user.getEmail();                       // email = login identifier in our model
    }

    // 3 booleans for advanced auth features (account expiry, lockout, password rotation)
    // We don't implement these yet → always true (features disabled)
    // Future: compare against accountExpiresAt/lockedAt/passwordChangedAt columns
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }

    // Admin-approval integration: enabled=false → Spring throws DisabledException on login
    // GlobalExceptionHandler (MT17) will return clean 403 "Account pending approval"
    @Override
    public boolean isEnabled() {
        return user.isEnabled();
    }
}
```

---

### `CustomUserDetailsService.java`

**Path:** `src/main/java/com/commerce/identity/security/CustomUserDetailsService.java`
**Created in:** MT12
**Purpose:** Implements Spring Security's `UserDetailsService` — loads user by email from DB. Called by `AuthenticationManager` during login (MT13+). Side effect: eliminates Spring Boot's "generated security password" log.

**Link:** [MT12 CustomUserDetails + Service](revision/MT12_custom_user_details.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.user.UserEntity;
import com.commerce.identity.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service                  // singleton bean (unlike CustomUserDetails which is per-login)
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;      // final + constructor injection

    @Override
    @Transactional(readOnly = true)                   // read-only transaction: skips dirty check, future replica routing
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // "username" = email in our model (per CustomUserDetails.getUsername())
        UserEntity user = userRepository.findByEmail(username)
            // CRITICAL: throw UsernameNotFoundException (NOT our ResourceNotFoundException)
            // Spring Security's AuthenticationManager specifically catches this and wraps
            // as generic 401 AuthenticationException → prevents email enumeration attacks
            // (OWASP A07:2021 — Identification and Authentication Failures)
            .orElseThrow(() -> new UsernameNotFoundException(
                "User with username : " + username + " not found !"));

        // Wrap entity in Spring Security's expected UserDetails shape
        return new CustomUserDetails(user);
    }
}
```

---

## Resources

### `application.properties`

**Path:** `src/main/resources/application.properties`
**Created in:** MT2 | **Updated in:** MT4 (Flyway props), MT24 (actuator), MT25 (springdoc), **MT26 (`server.port` + `spring.profiles.active` made configurable with defaults)**
**Purpose:** Base configuration — environment-agnostic defaults. Loaded in all profiles. Values like `server.port` and `spring.profiles.active` use `${VAR:default}` syntax so env vars can override in containerized deployments.

**Link:** [MT2 config layering](revision/MT2_config_layering.md) · [MT4 Flyway](revision/MT4_flyway_v1_migration.md) · [MT26 prod + env vars](revision/MT26_prod_profile_env_vars.md)

```properties
# Service identity — used as log prefix [identity-service] + future distributed tracing + Eureka name
spring.application.name=identity-service

# HTTP listen port (identity=8081; catalog=8082; future services get 8083+)
server.port=8081

# Default profile when no explicit env var — dev-friendly (prod explicitly overrides via SPRING_PROFILES_ACTIVE=prod)
# NOTE: plural "profiles" (not singular "profile") — silent typo footgun
spring.profiles.active=dev

# Disable OSIV (Open Session In View) — anti-pattern for microservices
# Prevents lazy-load bugs + N+1 queries at view rendering phase
spring.jpa.open-in-view=false

# Flyway enablement (defaults are true + classpath:db/migration; explicit for self-documenting + override surface)
spring.flyway.enabled=true
spring.flyway.locations=classpath:db/migration
```

---

### `application-dev.properties`

**Path:** `src/main/resources/application-dev.properties`
**Created in:** MT2 | **Updated in:** MT3 (DataSource), MT14 (jwt.secret, jwt.expiration, jwt.issuer)
**Purpose:** Dev-only overrides — verbose logging, local DB credentials.

```properties
# DEBUG logs for our own code — see log.debug() output during development
logging.level.com.commerce.identity=DEBUG

# Spring MVC request processing DEBUG — see handler mapping, validation flow
# Prod toggle to INFO (log volume cost at scale)
logging.level.org.springframework.web=DEBUG

# DataSource — dev MySQL
# JDBC URL minimal — modern driver auto-negotiates SSL + timezone
# DON'T add ?useSSL=false → breaks caching_sha2_password auth
spring.datasource.url=jdbc:mysql://localhost:3306/identity_v2
spring.datasource.username=root
spring.datasource.password=ash@Compunnel09
# Password hardcoded for dev convenience; prod uses env vars (per prod file)

spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# JPA/Hibernate: Hibernate validates entity ↔ DB schema at boot; Flyway owns schema changes
spring.jpa.hibernate.ddl-auto=validate
# Do NOT set spring.jpa.database-platform — Hibernate 6 auto-detects (MySQL8Dialect deprecated)
```

---

### `application-prod.properties`

**Path:** `src/main/resources/application-prod.properties`
**Created in:** MT2 | **Updated in:** MT3 (DataSource env vars), MT14 (jwt.secret via `${JWT_SECRET}`), **MT26 (full rewrite with hardening + documentation)**
**Purpose:** Production profile with all secrets as env var placeholders (fail-fast on missing) + production hardening overrides (Swagger disabled, Actuator minimized, health details hidden).

**Link:** [MT26 revision note](revision/MT26_prod_profile_env_vars.md)

```properties
# ========================================================================
# REQUIRED env vars (startup fails if missing):
#   DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET
# OPTIONAL env vars (with defaults):
#   SERVER_PORT, JWT_EXPIRATION, JWT_ISSUER
# ========================================================================

# Logging
logging.level.com.commerce.identity=INFO
logging.level.org.springframework.web=INFO
logging.level.org.hibernate=WARN   # prevents SQL query logging (PII leak defense)

# DataSource — secrets from env (no defaults → fail-fast)
spring.datasource.url=${DB_URL}
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

spring.jpa.hibernate.ddl-auto=validate

# JWT — secret required, others with defaults
jwt.secret=${JWT_SECRET}
jwt.expiration=${JWT_EXPIRATION:1h}
jwt.issuer=${JWT_ISSUER:identity-service-v2}

# Production hardening
springdoc.swagger-ui.enabled=false              # disable API surface enumeration
springdoc.api-docs.enabled=false
management.endpoints.web.exposure.include=health,prometheus    # minimum surface
management.endpoint.health.show-details=never    # don't leak DB status to anon
```

**Key hardening rationale:**
- Secrets never default — missing env var crashes startup (catch at deploy, not first request)
- Swagger off — prevents API enumeration + resource consumption
- Actuator restricted — `/env` leaks partial secret values, `/loggers` allows runtime log manipulation
- Health details hidden — anonymous `/health` only sees `{"status":"UP"}`, no DB/disk details
- Hibernate WARN — prevents SQL query logging (query params may contain PII)

### Local workflow files

**`.env`** (git-ignored) — local prod-mode testing with `export`-prefixed vars:
```bash
export SPRING_PROFILES_ACTIVE=prod
export DB_PASSWORD="actual_password"
export JWT_SECRET="actual_secret"
# ... etc
```

Usage: `source .env && ./mvnw spring-boot:run`

**`.env.example`** (committed) — template documenting required vars with placeholder values. New developers: `cp .env.example .env` → fill real values → `source`.

**`.gitignore`** — contains `.env` + `.env.*` patterns to prevent accidental commit.

---

### `V1__create_users_table.sql`

**Path:** `src/main/resources/db/migration/V1__create_users_table.sql`
**Created in:** MT4
**Purpose:** Flyway's first migration — creates `users` table matching UserEntity (MT6) fields. Immutable once applied (checksum-enforced).

**Link:** [MT4 Flyway](revision/MT4_flyway_v1_migration.md)

```sql
-- "V1__" prefix: V = Versioned migration, 1 = version, __ = DOUBLE underscore (single = Flyway silent-skip)
-- Filename description "create_users_table" stored in flyway_schema_history.description

CREATE TABLE users (
    id            BIGINT        NOT NULL AUTO_INCREMENT,     -- maps to BaseEntity.id (Long) + IDENTITY strategy
    email         VARCHAR(100)  NOT NULL,                     -- login identifier; buffer for real emails (RFC max 254, practical <100)
    password_hash VARCHAR(255)  NOT NULL,                     -- BCrypt 60 chars + buffer for future Argon2 (~97)
    first_name    VARCHAR(100)  NOT NULL,                     -- i18n friendly: separate first/last for cultural variations
    last_name     VARCHAR(100)  NOT NULL,
    role          VARCHAR(20)   NOT NULL,                     -- enum as STRING (self-documenting + refactor-safe vs ORDINAL INT)
    enabled       BOOLEAN       NOT NULL DEFAULT FALSE,       -- admin-approval pattern: register → pending → approve → enabled
    created_at    DATETIME(6)   NOT NULL,                     -- (6) = microsecond precision for Instant (default DATETIME = seconds)
    updated_at    DATETIME(6)   NOT NULL,

    CONSTRAINT pk_users PRIMARY KEY (id),                     -- named constraint (debuggable in MySQL error messages)
    CONSTRAINT uk_users_email UNIQUE (email)                  -- enforces one-account-per-email business rule
) ENGINE = InnoDB                                             -- transactional, FK-aware, row-level locking (MySQL 8 default)
  DEFAULT CHARACTER SET utf8mb4                               -- real UTF-8 (4-byte); NEVER MySQL's legacy "utf8" (3-byte, broken)
  COLLATE = utf8mb4_unicode_ci;                               -- case-insensitive Unicode comparisons (email search case-blind)
```

---

## Tests

### `IdentityServiceApplicationTests.java`

**Path:** `src/test/java/com/commerce/identity/IdentityServiceApplicationTests.java`
**Created in:** MT1
**Purpose:** Smoke test — boots the full Spring context to verify no wiring errors. If any bean fails (missing dep, bad config, mismatch), this test fails at boot. Cheapest sanity check.

```java
package com.commerce.identity;        // MUST match main class package for @SpringBootTest discovery

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest                       // boots full ApplicationContext in test mode
                                      // Walks UP package tree looking for @SpringBootConfiguration (our main class)
public class IdentityServiceApplicationTests {

    @Test
    void contextLoads() {
        // Empty body — the test IS the context boot
        // If context initialization throws anything, JUnit records as test failure
    }
}
```

---

### `AuthService.java`

**Path:** `src/main/java/com/commerce/identity/security/AuthService.java`
**Created in:** MT13
**Purpose:** Service interface for authentication operations. MT13 minimal (just `login`); MT28 will add `refreshToken(RefreshRequest)`.

**Link:** [MT13 login endpoint](revision/MT13_login_endpoint.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;

public interface AuthService {
    // Login takes email+password, returns accessToken (JWT in MT14) + user profile
    LoginResponse login(LoginRequest request);
}
```

---

### `AuthServiceImpl.java`

**Path:** `src/main/java/com/commerce/identity/security/AuthServiceImpl.java`
**Created in:** MT13 | **Updated in:** MT14 (inject `JwtService`, replace placeholder `"eyz..."` with `jwtService.issueToken(user)`)
**Purpose:** Business logic for login. Uses Spring Security's `AuthenticationManager` to validate credentials (lookup via CustomUserDetailsService + BCrypt password match + status checks), extracts authenticated principal, returns LoginResponse with placeholder token (MT14 wires real JWT).

**Link:** [MT13 login endpoint](revision/MT13_login_endpoint.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.user.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    // Injected from SecurityConfig's @Bean AuthenticationManager definition
    private final AuthenticationManager authenticationManager;
    // Reused from user feature slice for entity → DTO conversion
    private final UserMapper userMapper;

    @Override
    @Transactional                                              // Redundant for effectively-read-only auth flow; harmless
    public LoginResponse login(LoginRequest request) {
        // Build unauthenticated token with raw credentials.
        // AuthenticationManager internally:
        //   1. Calls CustomUserDetailsService.loadUserByUsername(email) → CustomUserDetails
        //   2. PasswordEncoder.matches(input, userDetails.getPassword()) — BCrypt comparison
        //   3. Checks isEnabled/isAccountNonExpired/isAccountNonLocked/isCredentialsNonExpired
        //   4. On success: returns Authentication with populated principal + authorities
        //   5. On failure: throws typed exception (BadCredentials/Disabled/Locked/Expired)
        Authentication authentication = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password())
        );

        // Cast principal — safe because our UserDetailsService always returns CustomUserDetails
        // Cast gives access to our custom getUser() method (not in UserDetails interface)
        CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();

        // TODO MT14: replace placeholder with jwtService.issueToken(user) — real JWT
        String accessToken = "eyz...";

        // Convert UserEntity → safe outbound DTO (no passwordHash in UserResponse → LoginResponse)
        return userMapper.toLoginResponse(accessToken, user.getUser());
    }
}
```

---

### `AuthController.java`

**Path:** `src/main/java/com/commerce/identity/security/AuthController.java`
**Created in:** MT13
**Purpose:** REST endpoint for login. POST `/api/v1/auth/login` returns `LoginResponse` with 200 OK (not 201 — login is action completion, not resource creation).

**Link:** [MT13 login endpoint](revision/MT13_login_endpoint.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")                              // NEW base path — separates auth from user management
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;                   // interface injection (DIP)

    @PostMapping("/login")                                    // final URL: POST /api/v1/auth/login
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request) {       // @Valid triggers Bean Validation on DTO
        LoginResponse response = authService.login(request);
        // 200 OK (NOT 201 Created) — login is an action, not a resource creation
        // No Location header — nothing to point to
        return ResponseEntity.ok(response);
    }
}
```

---

### `LoginRequest.java`

**Path:** `src/main/java/com/commerce/identity/security/dto/request/LoginRequest.java`
**Created in:** MT13
**Purpose:** Inbound DTO for login. Record (immutable) with validation. `toString()` override CRITICAL — prevents password leak in logs (same security rationale as CreateUserRequest MT8).

**Link:** [MT13 login endpoint](revision/MT13_login_endpoint.md)

```java
package com.commerce.identity.security.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank(message = "Email is a required field")
    @Email(message = "Please enter a valid email")
    String email,

    @NotBlank(message = "Password is a required field")
    // NOTE: no @Size(min=8) on password — login validates "present", not "strong"
    // (user may be entering old/wrong password; don't gate on length)
    String password
) {
    // CRITICAL: password MUST NEVER appear in logs
    // Default record toString() includes all fields → password leak
    // Override selectively shows only email (safe for debugging)
    @Override
    public String toString() {
        return "LoginRequest : [" + email + "]";
    }
}
```

---

### `LoginResponse.java`

**Path:** `src/main/java/com/commerce/identity/security/dto/response/LoginResponse.java`
**Created in:** MT13
**Purpose:** Outbound DTO for login success. Contains JWT access token (placeholder in MT13, real JWT in MT14) + full user profile.

**Link:** [MT13 login endpoint](revision/MT13_login_endpoint.md)

```java
package com.commerce.identity.security.dto.response;

import com.commerce.identity.user.dto.response.UserResponse;

public record LoginResponse(
    String accessToken,       // JWT for Authorization: Bearer header on subsequent requests
                               // Empty placeholder in MT13, real JWT populated by JwtService (MT14)
    UserResponse user          // Profile upfront — prevents immediate /me call after login (perf)
                               // No refreshToken yet — MT28 adds separately (can extend LoginResponse without breaking contract)
) {}
```

---

### `JwtProperties.java`

**Path:** `src/main/java/com/commerce/identity/config/JwtProperties.java`
**Created in:** MT14
**Purpose:** Type-safe JWT configuration — binds `jwt.*` properties from application-{profile}.properties. Record form, immutable. Validated at startup (startup fails if secret < 32 bytes OR any field missing).

**Link:** [MT14 JwtService + Properties](revision/MT14_jwt_service.md)

```java
package com.commerce.identity.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

// @ConfigurationProperties: binds jwt.* properties from application.properties to record fields
// Spring converts strings: "1h" → Duration (Spring Boot's DurationStyle parser)
@ConfigurationProperties(prefix = "jwt")
// @Validated: triggers Jakarta validation at bean creation (startup) — fail-fast on bad config
@Validated
public record JwtProperties(
    @NotBlank                                       // required, non-empty, non-whitespace
    @Size(min = 32)                                  // HS256 minimum key size (HMAC-SHA256 outputs 256 bits)
    String secret,

    @NotNull                                         // Duration object can't be null (not @NotBlank — that's for strings)
    Duration expiration,                              // e.g., "1h" from properties → Duration.ofHours(1)

    @NotBlank
    String issuer                                     // "iss" claim in every JWT — verifier checks match
) {}
```

**Activation:** registered as bean via `@EnableConfigurationProperties(JwtProperties.class)` on `IdentityServiceApplication` (MT14 update).

---

### `JwtService.java`

**Path:** `src/main/java/com/commerce/identity/security/jwt/JwtService.java`
**Created in:** MT14
**Purpose:** JWT creation + verification. `issueToken` builds signed JWT from UserDetails (called by AuthServiceImpl on login). `extractSubject`/`extractExpiration`/`extractRole` verify + decode claims (will be called by JwtAuthenticationFilter MT15+). `isTokenValid` business check (subject matches current user).

**Link:** [MT14 JwtService + Properties](revision/MT14_jwt_service.md)

**New sub-package `security/jwt/`** — isolates JWT infrastructure from other security classes. As JWT grows (filter MT15, JWKS MT31), stays organized.

```java
package com.commerce.identity.security.jwt;

import com.commerce.identity.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service                                            // business/service layer stereotype
@RequiredArgsConstructor                            // Lombok constructor for final jwtProperties
public class JwtService {

    private final JwtProperties jwtProperties;      // injected — from @EnableConfigurationProperties
    private SecretKey secretKey;                    // NOT final — built in @PostConstruct

    // Runs AFTER constructor + DI complete (bean lifecycle hook)
    // Perfect for derived state (secretKey derived from jwtProperties.secret())
    // Constructor should stay side-effect-free
    @PostConstruct
    private void initKeys() {
        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        // Keys.hmacShaKeyFor:
        //   - Validates key length (≥ 32 bytes for HS256, ≥ 48 for HS384, ≥ 64 for HS512)
        //   - Throws WeakKeyException if too short
        //   - Wraps bytes as SecretKey (jjwt's signWith requires SecretKey object)
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    // =============== TOKEN ISSUANCE (login flow — called by AuthServiceImpl) ===============

    public String issueToken(UserDetails user) {
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.expiration());

        // Our users have exactly one role — iterator().next() grabs first authority
        // For multi-role future: convert to List<String> claim
        String role = user.getAuthorities().iterator().next().getAuthority();

        return Jwts.builder()
            .subject(user.getUsername())                   // "sub" claim — user email (our username)
            .issuer(jwtProperties.issuer())                 // "iss" claim — trust-verification by downstream services
            .issuedAt(Date.from(now))                       // "iat" claim — issued at (Unix timestamp)
            .expiration(Date.from(expiry))                  // "exp" claim — auto-expiry; jjwt checks in parseSignedClaims
            .claim("role", role)                            // custom claim — authorization decisions (hasRole)
            .signWith(secretKey)                            // jjwt infers HS256/HS384/HS512 by key size (our 64-byte key → HS512)
            .compact();                                     // produces String: base64(header).base64(payload).base64(signature)
    }

    // =============== TOKEN VERIFICATION (will be called by JwtAuthenticationFilter MT15) ===============
    // Repetitive extractors (not generic) — chosen for clarity during learning phase
    // Future refactor: generic <T> T extractClaim(String, Function<Claims, T>) helper

    public String extractSubject(String token) {
        Claims claims = Jwts.parser()
            .verifyWith(secretKey)                          // signature verification with our key
            .build()
            .parseSignedClaims(token)                       // throws if invalid/expired/tampered
            .getPayload();                                  // Claims = payload JSON as Map-like object
        return claims.getSubject();
    }

    public Date extractExpiration(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        return claims.getExpiration();
    }

    public String extractRole(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        return claims.get("role", String.class);            // custom claim extraction with type cast
    }

    // Business logic: token's subject matches current user?
    // Note: expiration auto-checked by parseSignedClaims (throws ExpiredJwtException)
    public boolean isTokenValid(String token, UserDetails user) {
        String subject = extractSubject(token);
        return subject.equals(user.getUsername());
    }
}
```

**Key design decisions:**
- **`UserDetails` parameter** (interface) over `CustomUserDetails` (concrete) — minimum coupling, reusable for future OAuth2/LDAP UserDetails impls (Dependency Inversion Principle)
- **Minimal 5 claims** (sub/iss/iat/exp/role) — industry best practice; no firstName/lastName/email (bandwidth/staleness/PII concerns)
- **HS512 auto-selected** by jjwt because our 64-byte secret triggers that algorithm (stronger than HS256 we initially planned; no code change needed; MT31 replaces with RS256 anyway)

---

### `SecurityErrorResponseWriter.java`

**Path:** `src/main/java/com/commerce/identity/security/SecurityErrorResponseWriter.java`
**Created in:** MT15
**Purpose:** Helper bean for filter-level JSON error responses. Servlet filter exceptions can't flow through `@RestControllerAdvice` (filters run before DispatcherServlet). This class writes `ErrorResponse` JSON directly to the servlet response — same shape as GlobalExceptionHandler responses for API consistency. Used by JwtAuthenticationFilter's validation branches (MT16a-k) AND MT17 handlers (CustomAuthenticationEntryPoint + CustomAccessDeniedHandler) → 4-layer error consistency.

**Link:** [MT15 JWT filter skeleton](revision/MT15_jwt_filter_skeleton.md)

```java
package com.commerce.identity.security;

import com.commerce.identity.common.dto.response.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

// @Component because this IS a Spring bean (NOT a Filter — no auto-registration conflict)
@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {

    // Spring Boot auto-configures this with sensible defaults + spring.jackson.* properties applied
    // Singleton — reused across all filter invocations
    private final ObjectMapper objectMapper;

    // Called by JwtAuthenticationFilter branches to write structured error JSON
    public void write(HttpServletResponse response,
                      HttpStatus status,
                      String message,
                      String path) throws IOException {
        // Set HTTP status line (e.g., "HTTP/1.1 401 Unauthorized")
        response.setStatus(status.value());
        // Set Content-Type: application/json header (tells client to parse as JSON)
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        // UTF-8 encoding (servlet default often ISO-8859-1 — breaks international text)
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        // Build ErrorResponse record (MT5) — same shape as GlobalExceptionHandler responses for consistency
        ErrorResponse body = ErrorResponse.of(
            status.value(),              // int 401
            status.getReasonPhrase(),    // "Unauthorized"
            message,                     // caller-provided
            path                         // request URI
        );

        // Jackson serializes record → JSON, writes to response writer, flushes
        // Alternative objectMapper.writeValueAsString() + manual write: wasteful intermediate String
        objectMapper.writeValue(response.getWriter(), body);
    }
}
```

**Why not use `response.sendError()`:** triggers Spring Boot's default `/error` endpoint with generic response shape — breaks API contract consistency. Direct JSON writing gives us full control.

---

### `JwtAuthenticationFilter.java`

**Path:** `src/main/java/com/commerce/identity/security/jwt/JwtAuthenticationFilter.java`
**Created in:** MT15 | **Expanded in:** MT16a-k (ALL 11 branches COMPLETE) ✅
**Purpose:** HTTP filter intercepting every request. Extracts JWT from Authorization header, verifies it via JwtService, populates SecurityContext so protected endpoints know "who's calling." 11 validation branches (null header → pass-through, 9 reject branches with distinct 401 messages, happy path setting SecurityContext). Bridge between stateless JWT verification and Spring's per-request stateful authentication model.

**Links:**
- [MT15 JWT filter skeleton](revision/MT15_jwt_filter_skeleton.md) — structure + why no `@Component`
- [MT16 JWT filter branches](revision/MT16_jwt_filter_branches.md) — per-branch deep dive + interview framings

```java
package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Date;

// NO @Component — Spring Boot would auto-register at servlet level
//   + SecurityConfig's addFilterBefore → DOUBLE registration → filter runs twice
// Solution: no annotation; SecurityConfig constructs manually via `new`
@RequiredArgsConstructor
// OncePerRequestFilter → exactly once per HTTP request (not per dispatcher)
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    // UserDetailsService interface (not concrete) — DIP, future OAuth2 compat
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        // MT16a — no/blank header → let authorization layer decide
        //   public endpoints (/register, /login) pass; protected endpoints fail at AuthorizationFilter with 403
        //   isBlank() catches "   " whitespace-only (vs isEmpty which doesn't)
        if (authHeader == null || authHeader.isBlank()) {
            filterChain.doFilter(request, response);
            return;   // CRITICAL: without return, next branch NPEs on authHeader
        }

        // MT16b — non-Bearer scheme → 401
        //   "Bearer " with trailing space catches both wrong-scheme ("Basic xyz") AND
        //   "Bearer" alone (no space) in one check
        //   Case-sensitive — industry convention (RFC 6750 allows CI but strict is safer)
        if (!authHeader.startsWith("Bearer ")) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Unsupported Authorization scheme", request.getRequestURI());
            return;
        }

        // MT16c — empty token after Bearer → 401
        //   substring(7) safe because MT16b guaranteed "Bearer " prefix (length ≥ 7)
        //   .trim() defense vs clients that send "Bearer   " (trailing spaces)
        //   Specific "Empty Bearer token" message > generic "Invalid Token" from downstream parse failure
        String token = authHeader.substring(7).trim();
        if (token.isEmpty()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Empty Bearer token", request.getRequestURI());
            return;
        }

        // MT16d — expired token → 401 "Token Expired"
        //   jjwt's parseSignedClaims() AUTO-validates `exp` atomically with signature verify
        //   → ExpiredJwtException thrown during extractSubject; can't be checked via extractExpiration (same exception there)
        //   subject declared OUTSIDE try — needed in MT16f (null check), MT16h (loadUserByUsername), MT16j (mismatch)
        //   Catch specific-first (ExpiredJwtException extends JwtException) — Java requires subclass before superclass
        //   "Token Expired" distinct from "Invalid Token" (MT16e) → frontend routes to refresh-token flow vs force-logout
        // MT16e — any other jjwt failure + IllegalArgumentException defense → 401 "Invalid Token"
        //   Covers ~12 jjwt exception types: Malformed, Signature(tampered), Unsupported alg, MissingClaim, IncorrectClaim, etc.
        //   Multi-catch `|` dedups body across two distinct hierarchies (JwtException + java.lang.IllegalArgumentException)
        //   Generic message deliberate — per-subclass granularity leaks attack intel (OWASP; security verbose-internal-terse-external)
        //   Forward-compatible — new jjwt subclasses in future versions auto-handled via parent catch
        String subject;
        try {
            subject = jwtService.extractSubject(token);
        } catch (ExpiredJwtException e) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Token Expired", request.getRequestURI());
            return;
        } catch (JwtException | IllegalArgumentException e) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }

        // MT16f — null/blank subject defense → 401 "Invalid JWT subject"
        //   RFC 7519: `sub` claim is OPTIONAL — jjwt returns null if absent in payload JSON
        //   Without this: MT16h's loadUserByUsername(null) → NPE → 500
        //   `isBlank()` catches "", "   ", "\t\n" — any whitespace-only crafted subject
        //   Short-circuit `null` check first prevents NPE on .isBlank()
        //   Distinct "Invalid JWT subject" (token-bug) vs MT16h "User not found" (user-missing) vs MT16e "Invalid Token" (parse-failure)
        if (subject == null || subject.isBlank()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid JWT subject", request.getRequestURI());
            return;
        }

        // MT16g — null-exp policy defense → 401 "Invalid Token"
        //   RFC 7519: `exp` is OPTIONAL. Our business policy: REQUIRED.
        //   MT16d catches past-exp via ExpiredJwtException (jjwt auto-validates when present);
        //   this catches the silent-pass gap when exp is ABSENT (perpetual-token attack surface).
        //   Safe to call extractExpiration here — MT16d/e already proved parse succeeds;
        //   if exp absent → claims.getExpiration() returns null, no throw.
        //   Only null-check — MT16d owns "past" semantics. Separation of concerns, no duplicate clock-skew logic.
        //   Generic "Invalid Token" message — "Missing expiration" would leak policy to attackers.
        //   OWASP A01 (Broken Access Control) defense vs leaked-key, buggy-sibling-service, own-regression.
        Date expiration = jwtService.extractExpiration(token);
        if (expiration == null) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }

        // MT16h — DB user lookup; UsernameNotFoundException → 401 "User not found"
        //   Stateless-JWT + stateful-authorization hybrid pattern:
        //     JWT = authentication fact (who claims to be who);
        //     DB  = authorization fact (do they still exist + current state)
        //   Catches deleted-user scenarios (crypto-valid token after admin deletion)
        //   ~1 DB query per authenticated request — mitigated via Redis cache in Phase 5
        //   UserDetails interface type (NOT CustomUserDetails) for DIP + future OAuth2/SSO compat
        //   Reuses `subject` from MT16d — don't re-extract (wasteful + uncaught exception risk)
        //   `userDetails` declared outside try — reused in MT16i (status), MT16j (mismatch), MT16k (SecurityContext)
        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(subject);
        } catch (UsernameNotFoundException ex) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "User not found", request.getRequestURI());
            return;
        }

        // MT16i — account status checks (4 separate branches, distinct messages)
        //   Continuous enforcement: login-time check happens in AuthenticationManager,
        //   but token-level re-check gives admin REAL-TIME revocation power (disable in DB → immediate fail)
        //   4 separate `if`s over compound `&&` — distinct messages for ops debugging + easier per-check logging
        //   "Non" naming trap: isAccountNonLocked() == true means OK (safe default = true)
        //   Spring alternative: `new AccountStatusUserDetailsChecker().check(userDetails)` + typed exception handlers
        //   We did manual for explicit response-format control pre-MT17 ExceptionHandler infrastructure
        if (!userDetails.isEnabled()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account disabled", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonLocked()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account locked", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonExpired()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account expired", request.getRequestURI());
            return;
        }
        if (!userDetails.isCredentialsNonExpired()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Credentials expired", request.getRequestURI());
            return;
        }

        // MT16j — subject vs loaded username mismatch → 401 "Invalid principal"
        //   Final sanity check before SecurityContext build
        //   Catches case-normalization divergence (DB vs token), UserDetailsService fuzzy-match bugs, DB identity swaps
        //   Zero cost — single string compare, defense-in-depth
        //   Case-sensitive deliberate — we enforce lowercase at registration
        //   "Invalid principal" = conventional security terminology, no internals leak
        //   Interview-adjacent: CVE-2020-9484 Tomcat case-insensitive session ID — case-norm is real attack surface
        if (!subject.equals(userDetails.getUsername())) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid principal", request.getRequestURI());
            return;
        }

        // MT16k — HAPPY PATH: build Authentication object + set SecurityContext
        //   .authenticated() 3-arg static factory (NOT .unauthenticated() 2-arg which is for AuthenticationManager verification)
        //   principal = UserDetails; credentials = null (post-auth, Spring wipes; token leak anti-pattern); authorities = ROLE_* from CustomUserDetails
        //   setDetails: attaches remote IP + session ID (WebAuthenticationDetailsSource) for audit logging / debugging
        //   SecurityContextHolder uses ThreadLocal<SecurityContext> — per-request per-thread, no cross-request pollution
        //   NO manual cleanup — SecurityContextPersistenceFilter clears thread-local at request end
        //   NO return after doFilter — MT16k is terminal; method ends naturally
        //   Downstream readers: AuthorizationFilter (URL rules), @PreAuthorize (method rules), @AuthenticationPrincipal (controller injection)
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );
        authentication.setDetails(
                new WebAuthenticationDetailsSource().buildDetails(request)
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);
        //   g: null-exp policy defense → 401
        //   h: UsernameNotFoundException → 401 "User not found"
        //   i: account status checks (disabled/locked/expired/credentials) → 401
        //   j: subject vs user.getUsername() mismatch → 401
        //   k: HAPPY PATH — build UsernamePasswordAuthenticationToken(authenticated), set SecurityContext

        // Temporary pass-through until MT16k wires happy-path SecurityContext
        filterChain.doFilter(request, response);
    }
}
```

**Key design: filter is NOT a Spring bean**
- No `@Component`/`@Service` annotation
- Constructed manually in `SecurityConfig.filterChain()` via `new`
- Dependencies passed via constructor (hybrid DI: Spring → SecurityConfig → manual → filter)
- Single registration via `addFilterBefore` → single invocation per request

**Branch decision table (so far)**

| Branch | Trigger | Response | Rationale |
|---|---|---|---|
| MT16a | No/blank Authorization header | Pass-through to next filter | Separation: auth filter extracts credentials when present; authz filter decides if required |
| MT16b | Scheme is not `Bearer ` (with space) | 401 "Unsupported Authorization scheme" | Fail-fast on wrong scheme; prevents meaningless JWT parse attempts |
| MT16c | `Bearer ` followed by empty/whitespace | 401 "Empty Bearer token" | Specific diagnostic > confusing `MalformedJwtException` downstream |
| MT16d | Valid structure/signature, `exp` in past | 401 "Token Expired" | Enables frontend refresh-token UX; distinct from "Invalid Token" |
| MT16e | Malformed/tampered/unsupported/null-arg | 401 "Invalid Token" | Generic catch-all, ~12 jjwt exception types, no attack intel leak |
| MT16f | Null/blank subject after parse | 401 "Invalid JWT subject" | Prevents downstream NPE; distinguishes token-bug from user-missing |
| MT16g | `exp` claim absent (missing entirely) | 401 "Invalid Token" | Enforces business policy (exp required); prevents perpetual-credential attack |
| MT16h | User not in DB (deleted / never existed) | 401 "User not found" | Stateless-JWT + stateful-authz hybrid; DB lookup via `loadUserByUsername` |
| MT16i | Account disabled/locked/expired/creds-expired | 401 (4 distinct messages) | Continuous state enforcement; real-time admin revocation; "Non" naming |
| MT16j | subject ≠ userDetails.getUsername() | 401 "Invalid principal" | Final sanity; catches case-norm + UserDetailsService drift bugs |
| **MT16k** | **All checks pass** | **Authenticated — SecurityContext populated** | **THE authentication step; bridge from stateless JWT to Spring's per-request model** |

**Why NOT use `extractExpiration()` to check expiry**
- `extractExpiration()` calls `parseSignedClaims()` internally
- jjwt auto-validates `exp` during parse → throws `ExpiredJwtException` BEFORE `claims.getExpiration()` reached
- Expired token → method throws, can't return the Date
- Disabling jjwt validation via fake `.clock()` + manual check = anti-pattern (loses clock-skew tolerance, duplicates library logic, "roll your own crypto" smell)
- `extractExpiration()` method stays for post-successful-parse uses: logging, refresh-token eligibility (MT28), client hints

---

### `CustomAuthenticationEntryPoint.java`

**Path:** `src/main/java/com/commerce/identity/security/CustomAuthenticationEntryPoint.java`
**Created in:** MT17
**Purpose:** Fires when request reaches a protected URL without authentication (anonymous principal fails). Spring's `ExceptionTranslationFilter` invokes `commence()` after catching `AccessDeniedException` from `AuthorizationFilter` and determining the principal was anonymous. Converts Spring's default 403 empty-body response into a proper **401 JSON "Authentication Required"** via `SecurityErrorResponseWriter` (shape parity with GlobalExceptionHandler + MT16 filter).

**Link:** [MT17 security exception handlers](revision/MT17_security_exception_handlers.md)

```java
@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException, ServletException {
        errorResponseWriter.write(
                response, HttpStatus.UNAUTHORIZED,
                "Authentication Required", request.getRequestURI()
        );
    }
}
```

**Key decisions:**
- `@Component` SAFE here (unlike JwtAuthenticationFilter) — wired explicitly via `.exceptionHandling(...)` DSL, no double-registration risk
- Generic message "Authentication Required" (not "Token Missing") — technology-agnostic for future OAuth2/cookies/API-key support; minimal info leak
- `AuthenticationException` param ignored — could log for observability (deferred to Phase 5)

---

### `CustomAccessDeniedHandler.java`

**Path:** `src/main/java/com/commerce/identity/security/CustomAccessDeniedHandler.java`
**Created in:** MT17
**Purpose:** Fires when request is authenticated but user lacks required role/permission (e.g., ROLE_USER hitting `@PreAuthorize("hasRole('ADMIN')")` endpoint). `ExceptionTranslationFilter` catches `AccessDeniedException` and invokes `handle()` when principal is NOT anonymous. Produces **403 JSON "Access Denied"** via `SecurityErrorResponseWriter`.

**Link:** [MT17 security exception handlers](revision/MT17_security_exception_handlers.md)

```java
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException, ServletException {
        errorResponseWriter.write(
                response, HttpStatus.FORBIDDEN,
                "Forbidden , Access Denied", request.getRequestURI()
        );
    }
}
```

**Key decisions:**
- Status 403 FORBIDDEN (not 401) — user IS authenticated, just lacks permission
- Generic "Access Denied" message — no role name leak
- Same SecurityErrorResponseWriter reuse → 4-layer JSON shape consistency

**⚠️ Important — this handler ONLY fires for URL-level `.hasRole()` denials from `AuthorizationFilter`. `@PreAuthorize` denials bypass this entirely (AOP-thrown AuthorizationDeniedException bubbles past filter chain → caught by `GlobalExceptionHandler.handleAccessDenied` instead). Currently dormant because SecurityConfig has no URL-level `.hasRole()` rules — kept for Phase 7 integration + defense-in-depth.

**The 401 vs 403 distinction (interview staple):**
- **401 Unauthorized** = "I don't know who you are" → `CustomAuthenticationEntryPoint`
- **403 Forbidden** = "I know you, but you can't do this" → `CustomAccessDeniedHandler`
- Spring default (no handlers configured) returns **403 for both** — semantically wrong

**SecurityConfig wiring:**
```java
.exceptionHandling(e -> e
        .authenticationEntryPoint(authenticationEntryPoint)
        .accessDeniedHandler(accessDeniedHandler))
```

---

## Phase 5 — Operability files

### `common/filter/CorrelationIdFilter.java`

**Path:** `src/main/java/com/commerce/identity/common/filter/CorrelationIdFilter.java`
**Created in:** MT23
**Purpose:** Cross-request tracing. Reads `X-Correlation-Id` HTTP header or generates a UUID if absent, puts in SLF4J MDC (thread-local) so Logback auto-renders in every log line via `%X{correlationId:-}` pattern. Echoes the ID in response header for client/upstream reference. `try/finally` cleanup prevents Tomcat thread-pool MDC pollution (stale IDs leaking into next request on same thread). Uses `@Component + @Order(HIGHEST_PRECEDENCE)` so it runs before all other filters — JWT filter's logs include correlation ID.

**Link:** [MT23 revision note](revision/MT23_correlation_id_mdc_logback.md)

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {
    // Reads X-Correlation-Id header or generates UUID
    // MDC.put("correlationId", id) + response.setHeader(...)
    // try { chain } finally { MDC.remove("correlationId") }
}
```

**Key design:**
- `@Component` SAFE here (unlike JwtAuthenticationFilter) — not added in SecurityConfig, so single registration via servlet auto-registration
- `isBlank()` not `isEmpty()` — catches whitespace-only header values
- `MDC.remove(key)` not `MDC.clear()` — respects other filters' MDC entries
- Response header echo enables frontend monitoring (Sentry, Datadog RUM) to auto-capture

---

### `resources/logback-spring.xml`

**Path:** `src/main/resources/logback-spring.xml`
**Created in:** MT23
**Purpose:** Logback configuration with two profiles — dev (human-readable text + `%X{correlationId:-}` MDC render) and prod (JSON structured via `logstash-logback-encoder` for log aggregator consumption). File name MUST have `-spring.xml` suffix so Spring Boot loads it AFTER context initialization (enables `${spring.application.name}` placeholder resolution).

**Key sections:**
- `<springProperty>` bridges Spring config → Logback variable
- CONSOLE appender: human-readable `%d %-5level [%thread] [%X{correlationId:-}] %logger{36} - %msg%n` pattern
- JSON_CONSOLE appender: `LogstashEncoder` with `<customFields>{"service":"${appName}"}</customFields>` + MDC inclusion
- `<springProfile name="dev,default">` → CONSOLE (text) + `com.commerce` at DEBUG
- `<springProfile name="prod">` → JSON_CONSOLE + `com.commerce` at INFO

**pom.xml dep added:** `net.logstash.logback:logstash-logback-encoder:8.0`

---

### `common/dto/response/ErrorResponse.java` (MT23 modification)

**Updated in:** MT23 (added `correlationId` field)

Field order: `(timestamp, status, error, message, path, fieldErrors, correlationId)`. Both `of(...)` static factories now read current thread's `MDC.get("correlationId")` and include in the record. Makes correlation ID visible in error responses for user support tickets (user can copy the ID when reporting issues).

---

### `common/metrics/AuthMetrics.java`

**Path:** `src/main/java/com/commerce/identity/common/metrics/AuthMetrics.java`
**Created in:** MT24
**Purpose:** Business metrics bean exposing 3 Counters — `auth.login.success`, `auth.login.failure`, `auth.user.registered`. Pre-registered in constructor for O(1) atomic increment on hot path (no per-request lookup overhead). Injected into `AuthServiceImpl` (success + failure paths in `login()`) and `UserServiceImpl` (after successful `save()` in `register()`).

**Link:** [MT24 revision note](revision/MT24_micrometer_prometheus.md)

```java
@Component
public class AuthMetrics {
    private final Counter loginSuccessCounter;
    private final Counter loginFailureCounter;
    private final Counter userRegisteredCounter;

    public AuthMetrics(MeterRegistry meterRegistry) {
        this.loginSuccessCounter = Counter.builder("auth.login.success")
                .description("Successful login attempts").register(meterRegistry);
        // ... similar for failure + registered
    }

    public void incrementLoginSuccess() { loginSuccessCounter.increment(); }
    // ... failure + registered methods
}
```

**Key design:**
- `private final` fields — reference immutable, Counter's internal AtomicLong mutates safely (final locks reference, not internal state)
- Pre-registration in constructor avoids per-request lookup overhead
- Dot-notation metric names (`auth.login.success`) translated to Prometheus `auth_login_success_total`
- Global `application` tag added via `management.metrics.tags.application` property in application.properties
- High-cardinality tags (user emails, request IDs) deliberately AVOIDED — Prometheus memory explosion risk

**pom.xml deps added:**
- `spring-boot-starter-actuator`
- `io.micrometer:micrometer-registry-prometheus` (runtime scope)

**application.properties added:**
```properties
management.endpoints.web.exposure.include=health,info,prometheus,metrics,loggers,env
management.endpoint.health.show-details=always
management.metrics.tags.application=${spring.application.name}
management.metrics.distribution.percentiles-histogram.http.server.requests=true
management.metrics.distribution.percentiles.http.server.requests=0.5,0.95,0.99
```

---

### `config/OpenApiConfig.java`

**Path:** `src/main/java/com/commerce/identity/config/OpenApiConfig.java`
**Created in:** MT25
**Purpose:** Declares OpenAPI 3.0 spec metadata for springdoc-openapi auto-generated docs. Defines `Info` (title, version, contact, license) + Bearer `SecurityScheme` (HTTP/bearer/JWT) + global `SecurityRequirement` so Swagger UI renders "Authorize" button and lock icons on secured endpoints.

**Link:** [MT25 revision note](revision/MT25_openapi_swagger.md)

```java
@Configuration
public class OpenApiConfig {
    private static final String SECURITY_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI identityOpenAPI() {
        return new OpenAPI()
                .info(apiInfo())
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("JWT Bearer token obtained from /api/v1/auth/login")));
    }
    // apiInfo() private method with Info, Contact, License
}
```

**Key design:**
- Named constant `SECURITY_SCHEME_NAME` prevents typos when referencing from `@SecurityRequirement` annotations
- Global security requirement = default lock on all endpoints; override per-endpoint with `@SecurityRequirement(name="")` for public endpoints (/login, /register)
- `SecurityScheme.Type.HTTP` + `scheme("bearer")` + `bearerFormat("JWT")` tells Swagger UI the auth mechanism

**pom.xml dep added:**
`org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0`
(2.6.0 selected because it targets Spring Boot 3.3.0 — matches our pinned 3.3.5; latest 2.10.x targets Boot 3.5, incompatible)

**SecurityConfig permitAll added:** `/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**`

**Swagger UI:** `http://localhost:8081/swagger-ui.html`
**Machine-readable spec:** `http://localhost:8081/v3/api-docs`

---

### Modifications log for existing files (MT18-25)

#### `AuthController.java`
- **MT18:** added `/me` endpoint — later moved to UserController in MT25
- **MT25:** added `@Tag(name="Authentication")` on class

#### `UserController.java`
- **MT18:** added `PATCH /{id}/approve` with `@PreAuthorize("hasRole('ADMIN')")`
- **MT25:** added `@Tag(name="Users")` on class; added `@Operation(summary=...)` on `/me` + `/approve`; `/me` moved HERE from AuthController (REST resource semantics — `/api/v1/users/me`)

#### `UserService.java` + `UserServiceImpl.java`
- **MT18:** added `approve(Long id)` method
- **MT25:** added `me(CustomUserDetails principal)` method (supporting `/me` endpoint move)

#### `AuthServiceImpl.java`
- **MT24:** injected `AuthMetrics`, added `incrementLoginSuccess()` in try block, `incrementLoginFailure()` in catch block before re-throw

#### `UserServiceImpl.java`
- **MT24:** injected `AuthMetrics`, added `incrementUserRegistered()` after successful `save()` in `register()`

#### `GlobalExceptionHandler.java`
- **MT17:** added `@ExceptionHandler(AccessDeniedException.class)` — handles `@PreAuthorize` denials (AOP bubbles past filter chain, bypasses CustomAccessDeniedHandler). CRITICAL: import `org.springframework.security.access.AccessDeniedException`, NOT `java.nio.file.AccessDeniedException` (famous class-name collision)
- **MT25:** added `@ExceptionHandler(AuthenticationException.class)` — handles login wrong-password (BadCredentialsException → 401 "Invalid credentials"). Catches parent class so DisabledException, LockedException, etc. all covered. Generic message prevents email enumeration

#### `SecurityConfig.java`
- **MT17:** added `.exceptionHandling(e -> e.authenticationEntryPoint(...).accessDeniedHandler(...))` DSL block
- **MT18:** added `@EnableMethodSecurity` annotation (activates `@PreAuthorize` — silent security hole if forgotten)
- **MT24:** added `/actuator/**` to permitAll (dev; prod needs Spring Security restriction)
- **MT25:** added `/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**` to permitAll

---

## Future updates (as we continue)

As MT13+ adds files, this document will grow. Each new file section follows the same format:
- **Path** (relative)
- **Created in** (which MT; which MT updated if applicable)
- **Purpose** (why it exists)
- **Link** to revision note for deep concept
- **Full code with inline comments + per-line explanation**

Upcoming additions:
- **MT13:** `AuthService.java`, `AuthServiceImpl.java`, `AuthController.java`, `security/dto/request/LoginRequest.java`, `security/dto/response/LoginResponse.java`
- **MT14:** `security/jwt/JwtService.java`, `config/JwtProperties.java`
- **MT15-16:** `security/jwt/JwtAuthenticationFilter.java` (branch-by-branch build)
- **MT17:** `security/CustomAuthenticationEntryPoint.java`, `security/CustomAccessDeniedHandler.java`, `security/SecurityErrorResponseWriter.java`
- **MT18:** `UserController.java` updates (+me, +approve endpoints)
- **MT19-22:** test files (JUnit + Mockito + MockMvc + Testcontainers)
- **MT23-27:** operability (correlation IDs, metrics, OpenAPI, Docker)
- **MT28:** `refresh/` package (RefreshTokenEntity + flow)
- **MT29:** rate limiter config/filter
- **MT30:** outbox event publishing
- **MT31:** RS256 + JWKS controller
