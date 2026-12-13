# MT-P2 — CorrelationIdFilter + MDC + Logback

> **Status:** ✅ CLOSED (2026-12-13)
> **Scope:** Request-scoped correlation ID for distributed tracing. SLF4J MDC + Logback pattern/JSON output + ErrorResponse integration.
> **Started:** 2026-12-13
> **Closed:** 2026-12-13
> **Actual time:** ~2h (matches estimate)
> **Mirrors identity-service-v2 MT23 pattern.**

---

## Scope

Product-service me correlation ID infrastructure banaya — har HTTP request pe unique ID assign ho, MDC me store ho, logback pattern me auto-inject ho, response me echo ho, error JSON body me include ho, aur `finally` block me cleanup ho taaki thread-pool reuse se leak na ho.

**End of MT-P2 deliverable:**
- Har log line me correlation ID visible
- Response header `X-Correlation-Id` set
- Error JSON me `correlationId` field populated from MDC
- Thread cleanup safe

---

## Files

### NEW

- `pom.xml` — add `net.logstash.logback:logstash-logback-encoder:7.4`
- `common/filter/CorrelationIdFilter.java` — the filter
- `src/main/resources/logback-spring.xml` — dual-profile config (dev text + prod JSON)

### MODIFY

- `common/dto/response/ErrorResponse.java` — add `correlationId` field + factory reads from MDC

---

## Why this MT exists — The Problem

### Scenario: Prod at 3 AM
User complaint: "Order place karne pe 500 error aata hai."

**Without correlation ID:**
```
[12:34:56] INFO  order-service - POST /orders received
[12:34:56] INFO  product-service - GET /products/42 received
[12:34:56] INFO  identity-service - JWT verified for user X
[12:34:56] ERROR product-service - Database connection timeout
[12:34:56] INFO  order-service - POST /orders received   ← different user!
[12:34:57] ERROR order-service - Stock check failed
```
Debug nightmare — which `ERROR` belongs to which incoming request?

**With correlation ID:**
```
[12:34:56] INFO  [abc-123] order-service - POST /orders received
[12:34:56] INFO  [abc-123] product-service - GET /products/42 received
[12:34:56] INFO  [abc-123] identity-service - JWT verified
[12:34:56] ERROR [abc-123] product-service - Database connection timeout
[12:34:56] INFO  [def-456] order-service - POST /orders received  ← different ID
[12:34:57] ERROR [abc-123] order-service - Stock check failed
```

`grep "abc-123"` → full journey in one output. **#1 observability tool in distributed systems.**

---

## Concepts introduced

### 1. MDC (Mapped Diagnostic Context) — SLF4J thread-local

**What:** `Map<String, String>` associated with the **current thread** via ThreadLocal.

```java
MDC.put("correlationId", "abc-123");  // stored in THIS thread's map
MDC.get("correlationId");              // reads from THIS thread's map
MDC.remove("correlationId");           // removes from THIS thread's map
```

**Why thread-local:** Multiple concurrent requests on different threads. A global variable would get overwritten across threads. Thread-local = each thread has own MDC → parallel-safe.

### 2. Thread pool reuse — the CRITICAL gotcha

Tomcat threads **are reused** between requests:

```
Thread #5 handles Request A  → MDC.put("abc-123")
Thread #5 finishes, returns to pool (MDC still has "abc-123")
Thread #5 handles Request B  ← reused
  Filter starts → but if filter throws BEFORE MDC.put, 
  then logs would see stale "abc-123" from Request A! ❌
```

**Fix:** `try/finally` with `MDC.remove()`:
```java
try {
    MDC.put(KEY, correlationId);
    filterChain.doFilter(request, response);
} finally {
    MDC.remove(KEY);   // guaranteed cleanup, even on exception
}
```

### 3. Filter precedence — `@Order(Ordered.HIGHEST_PRECEDENCE)`

Multiple filters exist (CorrelationIdFilter, JwtAuthenticationFilter, Spring Security internals). Without `@Order`, run sequence is non-deterministic.

**CorrelationIdFilter MUST run first** so that:
- JWT auth failures also get correlation ID in their logs
- Security filter denials include correlation ID
- Error responses can read MDC to populate `correlationId` field

`Ordered.HIGHEST_PRECEDENCE` = `Integer.MIN_VALUE`. Lower number = earlier execution.

### 4. `OncePerRequestFilter` base class

Guarantees filter runs **exactly once per request**, even during internal forwards/dispatches. Without it, request forwards (error pages, `@AsyncRequestMapping`) re-enter filter chain → duplicate MDC puts/logs.

### 5. Header-first strategy — multi-service propagation

```java
String correlationId = request.getHeader("X-Correlation-Id");
if (correlationId == null || correlationId.isBlank()) {
    correlationId = UUID.randomUUID().toString();
}
```

**Why read header first:**
- At service edge (gateway/first service), generate new UUID
- Downstream services receive ID in header → use as-is (propagation)
- Result: **same correlation ID flows through ALL services in a request journey**

**Grep magic across services:**
```bash
grep "abc-123" order-service.log product-service.log inventory-service.log
# Shows full journey — order → product → inventory, all with same ID
```

### 6. Response echo

```java
response.setHeader("X-Correlation-Id", correlationId);
```

Client receives the ID → can quote in support tickets:
> User: "Order failed, trace ID: abc-123"
> Support: `grep "abc-123" logs` → instant find

Industry convention — AWS/GCP/Azure all send `X-Request-ID` in responses.

### 7. Entry + exit logs

```java
log.info("Incoming request {} {}", method, uri);
try { filterChain.doFilter(...); }
finally {
    log.info("Completed request {} {} status={}", method, uri, status);
    MDC.remove(KEY);
}
```

- Entry log = "request started" marker
- Exit log = "request ended with status X" marker
- Latency computable from timestamp diff
- Status code visible without deeper log dive

### 8. Logback `logback-spring.xml` — dual-profile config

**File naming:** Must be `logback-spring.xml` (NOT `logback.xml`) — Spring Boot auto-detects this for Spring profile support.

**Structure:**
```xml
<configuration>
  <springProperty name="appName" source="spring.application.name" defaultValue="unknown"/>
  
  <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
    <encoder>
      <pattern>%d{...} %-5level [%thread] [%X{correlationId:-}] %logger{36} - %msg%n</pattern>
    </encoder>
  </appender>
  
  <appender name="JSON_CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
    <encoder class="net.logstash.logback.encoder.LogstashEncoder">
      <customFields>{"service":"${appName}"}</customFields>
      <includeMdcKeyName>correlationId</includeMdcKeyName>
    </encoder>
  </appender>
  
  <springProfile name="dev,default">
    <root level="INFO"><appender-ref ref="CONSOLE"/></root>
    <logger name="com.commerce" level="DEBUG"/>
  </springProfile>
  
  <springProfile name="prod">
    <root level="INFO"><appender-ref ref="JSON_CONSOLE"/></root>
    <logger name="com.commerce" level="INFO"/>
  </springProfile>
</configuration>
```

**Key concepts:**

- **`<springProperty>`** — Bridge between Spring properties and Logback variables. `spring.application.name` → `${appName}` usable throughout XML.
- **Pattern conversion specifiers:**
  - `%d{fmt}` — timestamp
  - `%-5level` — log level, left-aligned, 5 chars min
  - `[%thread]` — thread name
  - `[%X{key:-default}]` — MDC lookup with fallback
  - `%logger{36}` — logger name, max 36 chars (auto-abbreviates packages)
  - `%msg%n` — message + newline
- **LogstashEncoder** — JSON output instead of text pattern
  - `<customFields>` — fixed JSON fields on every log (e.g., service name)
  - `<includeMdcKeyName>` — whitelist MDC keys that appear in JSON output
- **`<springProfile>`** — profile-aware config blocks; `"dev,default"` matches either
- **Logger hierarchy:**
  - `<root level="INFO">` catches everything not handled elsewhere
  - `<logger name="com.commerce" level="DEBUG"/>` specific override — DEBUG only for your code; INFO for Spring/Hibernate noise

### 9. ErrorResponse integration

**Record field added:**
```java
public record ErrorResponse(
    Instant timestamp,
    int status,
    String error,
    String message,
    String path,
    Map<String, String> fieldErrors,
    String correlationId         // NEW
) { ... }
```

**Factory methods read from MDC (API-stable):**
```java
public static ErrorResponse of(int status, String error, String message, String path) {
    String correlationId = MDC.get("correlationId");
    return new ErrorResponse(Instant.now(), status, error, message, path, null, correlationId);
}
```

**Why factory reads MDC (not caller passes):**
- Callers (GlobalExceptionHandler, SecurityErrorResponseWriter) unchanged
- Automation — no risk of callers forgetting to pass correlationId
- MDC is thread-local, factory runs on the request thread, so lookup always correct

**Why `correlationId` is LAST field:**
- JSON output key order follows record field order
- Keeping it last preserves existing API consumers' expectations (cosmetic)

---

## Q&A from this session

### Q1 (user): "If we are cleaning MDC.remove on every request, how will the state of same correlationId be maintained? Every request has different correlationId"

**Answer explained:**

**Two lifecycles exist:**

| Lifecycle | Scope | Behavior |
|---|---|---|
| **Per-request** (within ONE service) | One thread handles one HTTP request | MDC set at filter start → finally cleanup. New request = fresh MDC. |
| **Per-journey** (across MULTIPLE services) | One logical request flows through multiple services | Same correlation ID propagated via `X-Correlation-Id` header. Each service's MDC gets the SAME value. |

**Cleanup in `finally` doesn't break multi-service tracking** — each service's filter re-sets MDC from incoming header for ITS own request. Thread cleanup is **local hygiene**, not journey-wide reset.

User's realization mid-question: "oh I got it, we are doing this because 1 service will interact with multiple services so to track which failed we are doing this" — correct intent; nuance clarified:
- Cleanup is for THREAD reuse within a single service
- Cross-service propagation via HTTP header (same ID flows)

### Q2 (user): "Pr ye btao, hm log .log file to create nhi kr rhe to hm ye check kaha kregne, server k terminal pe?"

**Answer explained:**

**Short:** Yes, terminal/stdout — no `.log` file created.

**Why no file?** 12-factor app principle:
- Applications write to stdout/stderr only
- Log capture is infrastructure's responsibility (Docker, K8s, ELK, cloud)
- Benefits: no disk-full crashes, log rotation outside app, same code works across dev/prod/containerized

**Testing workflow:**
```bash
# Terminal 1 — app
source .env && ./mvnw spring-boot:run

# Terminal 2 — trigger request
curl -i http://localhost:8082/api/v1/products/me-check

# Terminal 1 shows the correlation-ID-tagged log lines live
```

**Capture options if needed:**
- `./mvnw spring-boot:run 2>&1 | tee product.log` — stream to file + terminal simultaneously
- `./mvnw ... > product.log 2>&1 &` + `tail -f product.log` — background + live view

**Interview talking point:**
> *"I log to stdout only — 12-factor principle. File rotation, retention, backup is infrastructure's responsibility. Same code path works in dev (terminal), Docker (docker logs), K8s (kubectl logs), cloud (CloudWatch/Stackdriver), ELK (Filebeat tails stdout). File-based app logging is an anti-pattern; it creates disk-full risks and breaks containerization."*

### Q3 (user): "Okay these logs things, we will test later, is it in the plan or not?"

**Answer explained:**

Not explicitly in plan as a dedicated item — but **naturally verifies at 3 moments:**

1. **order-service build (Week 4-5):** Cross-service HTTP call must preserve correlation ID — verified as part of integration flow
2. **Phase 7B Testcontainers (Week 11):** Integration tests include correlation ID assertions
3. **Phase 7C Jaeger tracing (Week 14):** OTel + MDC must agree — natural debug moment

**KIV (Keep In View) section added to SDE2_ROADMAP.md** to track items implemented but formally not verified yet.

### Q4 (user): "Can you explain me the full file `logback-spring.xml`"

**Answer:** Full line-by-line breakdown given. Key elements:

- `<springProperty>` — Spring→Logback variable bridge
- `<appender>` — where logs go (CONSOLE for dev text, JSON_CONSOLE for prod JSON)
- `<encoder>` — how logs format (pattern or Logstash JSON)
- `%X{key:-default}` — MDC lookup in pattern
- `<includeMdcKeyName>` — whitelist MDC keys in JSON
- `<springProfile>` — profile-aware config blocks
- Logger hierarchy — root level + specific overrides
- Why same root INFO in both profiles (noise control)
- Why `com.commerce` is DEBUG in dev + INFO in prod (verbosity tradeoff)

---

## Code highlights

### CorrelationIdFilter.java (complete)
```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class CorrelationIdFilter extends OncePerRequestFilter {
    private static final String MDC_KEY = "correlationId";
    private static final String HEADER_NAME = "X-Correlation-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain filterChain)
            throws ServletException, IOException {
        String correlationId = request.getHeader(HEADER_NAME);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(HEADER_NAME, correlationId);
        log.info("Incoming request {} {}", request.getMethod(), request.getRequestURI());

        try {
            filterChain.doFilter(request, response);
        } finally {
            log.info("Completed request {} {} status={}",
                    request.getMethod(), request.getRequestURI(), response.getStatus());
            MDC.remove(MDC_KEY);
        }
    }
}
```

### logback-spring.xml (complete)
See file structure in Concept 8 above.

### ErrorResponse.java (modified factory)
```java
public static ErrorResponse of(int status, String error, String message, String path) {
    String correlationId = MDC.get("correlationId");
    return new ErrorResponse(Instant.now(), status, error, message, path, null, correlationId);
}
```

---

## Bugs caught / design decisions

### Decision — No FileAppender
Industry best practice (12-factor). Writes to stdout only. User asked explicitly about this in Q2 — explained that Docker/K8s/ELK capture stdout externally.

### Decision — Entry + exit logs in filter
Pros: latency computable, status code visible without deeper dig
Cons: noise for high-traffic endpoints
Decision: keep — observability over conciseness; Phase 7B/7C adds sampling if needed

### Decision — `<includeMdcKeyName>correlationId` whitelist (not default all-MDC)
Prevents accidental sensitive-data leaks via future MDC puts (e.g., session IDs, user emails). Interview signal: security-by-default mindset.

### Decision — `com.commerce` DEBUG in dev, INFO in prod
Dev: full visibility for local debugging
Prod: disk/indexing cost + signal-to-noise ratio
Runtime override possible via actuator `/loggers` endpoint

### Decision — Factory reads MDC (vs caller passes)
Reasons:
- Zero changes to existing callers (GlobalExceptionHandler, SecurityErrorResponseWriter)
- Automation — no risk of forgotten param
- MDC is thread-local → factory runs on request thread → lookup always correct

### Bug caught — `%X{correlationId:-}` empty default vs `%X{correlationId:-NO_CORR}`
Both valid. Chose empty default for compactness in text pattern. Prod JSON output never shows this (field is null if MDC absent).

---

## Interview framing

### 90-second pitch
> *"MT-P2 adds request-scoped correlation IDs for distributed tracing. A servlet filter at `HIGHEST_PRECEDENCE` reads `X-Correlation-Id` from the request header or generates a UUID, stores it in SLF4J's MDC (thread-local), echoes it back in the response header, and cleans up in a `finally` block to prevent thread-pool reuse from leaking IDs. Logback pattern pulls `%X{correlationId}` into every log line automatically — zero code in controllers/services. Dual profile config: dev uses human-readable text pattern, prod uses `LogstashEncoder` for JSON ready for ELK/Loki aggregation. The service name is bridged from Spring properties via `<springProperty>` tag. Error JSON responses include the correlationId via MDC lookup inside the factory method — clients get the ID to quote in support tickets, matching the response header."*

### Follow-up Q&A ready

**Q: Why not just use OpenTelemetry?**
> *"OpenTelemetry adds span hierarchy + distributed trace propagation — richer than MDC correlation. That's Phase 7C scope. MDC is the minimal 'poor man's tracing' baseline every production system has. OTel's trace ID is the richer correlation ID in that stack. Both coexist."*

**Q: How does correlation propagate across services?**
> *"Inbound: filter reads `X-Correlation-Id` header or generates UUID. Outbound: RestClient interceptor reads MDC and injects into outbound request headers. Each downstream service repeats the inbound step. One grep across all service logs reveals full journey."*

**Q: What happens if MDC.remove() is skipped?**
> *"Thread pool reuse leak. Tomcat thread #5 handles request A with correlation `abc-123`, returns to pool, then handles request B. Without cleanup, request B's filter might log before MDC.put → sees stale `abc-123` → wrong correlation. Audit trail corrupted. `finally` block guarantees cleanup even on exception."*

**Q: Why log at filter entry AND exit?**
> *"Entry = 'request started' marker. Exit = 'request ended with status X' marker in `finally` (guaranteed even on exception). Together: latency computable from timestamp subtraction, status code visible without deeper log dive."*

**Q: Why JSON logs in prod?**
> *"Modern log aggregators (ELK, Loki, Datadog, Splunk) parse JSON natively — enables structured queries like `service: catalog-service AND level: ERROR AND correlationId: abc-123`. Text logs require brittle regex parsing. JSON also allows MDC keys to be top-level fields, searchable individually."*

**Q: How do you change log level in prod without restart?**
> *"Spring Boot Actuator `/actuator/loggers` endpoint. POST `{"configuredLevel": "DEBUG"}` to `/actuator/loggers/com.commerce.catalog.jwks` → immediately emits DEBUG logs from JWKS code. Tail logs → reproduce bug → set back to INFO. Zero-downtime debugging. Common SDE2 on-call pattern."*

---

## Pending enhancements (deferred)

- **RestClient outbound interceptor** — propagate correlation ID when product-service calls another service. Added in order-service build (Week 4-5).
- **WebClient correlation** — if we add reactive client later
- **Correlation in Kafka messages** — add correlation ID to event headers for cross-service async tracing (Phase 7B/7C)
- **Trace sampling** — reduce log volume for high-traffic endpoints in prod (Phase 7C with OTel)
- **OpenTelemetry integration** — trace ID + span ID + MDC correlation unified (Phase 7C)

---

## Next

**MT-P3 — Spring Data JPA Advanced** (~10h):
- Add Category entity + @ManyToOne
- Pagination + Sorting
- @Query JPQL + native
- Specifications (dynamic filters)
- Projections (interface + DTO)
- N+1 + @EntityGraph fix
- @Version optimistic locking
- @Lock pessimistic locking

Biggest teach session in product-service. ~60% interview hit topic.

---

## Reference

- Identity-v2 MT23 revision: `../../../identity-service-v2/docs/claude/revision/MT23_correlation_id_mdc_logback.md` — same pattern, original source
- Logback docs: [https://logback.qos.ch/manual/configuration.html](https://logback.qos.ch/manual/configuration.html)
- Logstash encoder: [https://github.com/logfellow/logstash-logback-encoder](https://github.com/logfellow/logstash-logback-encoder)
- MDC Javadoc: [https://www.slf4j.org/api/org/slf4j/MDC.html](https://www.slf4j.org/api/org/slf4j/MDC.html)
