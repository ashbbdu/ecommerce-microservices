# MT-P5 — Swagger / OpenAPI

> **Status:** ✅ CLOSED (2026-12-15)
> **Scope:** springdoc-openapi + OpenApiConfig bean + SecurityConfig permits + verified UI live.
> **Actual time:** ~30 min (vs 2h estimate — simple pattern, mostly copy from identity-v2 MT25)

---

## Files

- **pom.xml** — added `org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0`
- **config/OpenApiConfig.java** (NEW) — OpenAPI bean with Bearer JWT security scheme
- **security/SecurityConfig.java** — added `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` to permitAll

---

## Key design

### Global security requirement
```java
.addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
```
Every endpoint locked by default. Public endpoints override with `@SecurityRequirement(name = "")`.

### Security scheme definition
```java
new SecurityScheme()
    .type(SecurityScheme.Type.HTTP)
    .scheme("bearer")
    .bearerFormat("JWT")
```
Maps to `Authorization: Bearer <JWT>` header format. "JWT" is informational (helps consumers decode payload).

### Why scheme definition + requirement are separate
- **Scheme (in Components)** = definition ("what is bearerAuth?")
- **Requirement** = usage ("this endpoint requires bearerAuth")
- Enables reuse — one scheme referenced by multiple requirement contexts.

---

## Verification done

- ✅ `GET /v3/api-docs` returns valid OpenAPI JSON with info + security scheme
- ✅ `GET /swagger-ui.html` loads interactive UI
- ✅ "Authorize" button works — paste Bearer token → all endpoints auto-include

---

## Interview talking points

**Q: How did you add API documentation?**
> *"Springdoc-openapi via starter dependency. Custom `OpenAPI` bean provides metadata (title, contact, license) + global Bearer JWT security scheme. Springdoc scans `@RestController` classes via reflection to generate paths and operations. Added `/v3/api-docs` and `/swagger-ui/**` to Spring Security permitAll so consumers can access documentation without authentication. Each endpoint inherits global security by default — fail-safe; public endpoints would override with `@SecurityRequirement(name = \"\")`."*

**Q: springdoc vs springfox?**
> *"Springfox is OpenAPI 2.0 (Swagger 2) era, abandoned since 2020. Springdoc is the modern maintained choice supporting OpenAPI 3, Spring Boot 3+, WebFlux, Kotlin. Always pick springdoc for new projects."*

---

## Minor nit (not fixed, cosmetic)

Bean method named `identityOpenAPI` — copy-paste leftover from identity-v2 MT25. Should be `productServiceOpenAPI` or similar. Doesn't affect functionality. Flag for future cleanup.

---

## Next

**product-service officially complete.** Moving to order-service (Week 4 — Jan 3 target).
