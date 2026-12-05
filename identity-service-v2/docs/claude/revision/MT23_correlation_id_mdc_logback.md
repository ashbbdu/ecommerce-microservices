# MT23 — Correlation ID + MDC + JSON Logback (Hinglish)

> **Status:** ✅ Complete (2026-12-05) — First MT of Phase 5 (Operability)

## Scope

Cross-request tracing infrastructure. Every HTTP request gets a unique ID that appears in every log line + response headers + error bodies — enabling trace-based debugging across (future) microservices.

## Files

- **NEW** `common/filter/CorrelationIdFilter.java` — servlet filter (@Component + @Order HIGHEST_PRECEDENCE)
- **NEW** `src/main/resources/logback-spring.xml` — Logback config with dev + prod profiles
- **MODIFY** `pom.xml` — added `logstash-logback-encoder:8.0`
- **MODIFY** `common/dto/response/ErrorResponse.java` — added `correlationId` field + MDC read in factories

## Concepts introduced

### 1. **MDC (Mapped Diagnostic Context)** — SLF4J's thread-local map
- Put key-value pairs per thread
- Logback automatically includes in log output via `%X{key}` pattern
- Zero changes to existing `log.info()` calls — ambient context
- Thread-local = per-request isolation (Tomcat thread pool safe)

### 2. **Correlation ID propagation pattern**
- Read incoming `X-Correlation-Id` header (respect upstream services)
- Generate UUID if missing
- Echo back in response header (for client/upstream reference)
- Include in error response body (for support ticket workflow)

### 3. **Filter registration via `@Component` + `@Order`**
- `@Component` → Spring Boot auto-registers as servlet filter
- `@Order(Ordered.HIGHEST_PRECEDENCE)` → runs BEFORE all other filters (including Spring Security)
- Contrast with MT15 JwtAuthenticationFilter: NO `@Component` there (double-registration risk because also added via `.addFilterBefore()` in SecurityConfig)

### 4. **`logback-spring.xml` naming convention**
- `-spring.xml` suffix → Spring Boot loads AFTER context ready → `${spring.application.name}` resolves
- Plain `logback.xml` → loads too early → placeholders empty
- Industry convention for Spring Boot projects

### 5. **Spring profile-aware logging**
- `<springProfile name="dev,default">` → human-readable text (ConsoleAppender with pattern)
- `<springProfile name="prod">` → JSON structured (LogstashEncoder) for ELK/Loki/Datadog
- Same codebase, same `log.info()` calls, different output format per environment

### 6. **MDC cleanup trap** — CRITICAL
- Tomcat has thread pool (~200 threads)
- Request done → thread back to pool → MDC values persist if not cleaned
- Next request on same thread sees stale correlationId → cross-request pollution
- Fix: `try/finally` with `MDC.remove(key)`
- Use `MDC.remove(key)` not `MDC.clear()` — clear wipes OTHER filters' MDC entries

### 7. **Three-pronged correlation ID usability**
- Response header (`X-Correlation-Id`) — frontend monitoring tools auto-capture
- Error response body (`correlationId` field) — user copies to support ticket
- Log lines (via MDC) — developer greps across services

## Code highlights

### CorrelationIdFilter
```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String correlationId = request.getHeader("X-Correlation-Id");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        MDC.put("correlationId", correlationId);
        response.setHeader("X-Correlation-Id", correlationId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("correlationId");    // CRITICAL
        }
    }
}
```

### logback-spring.xml pattern (dev)
```
%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] [%X{correlationId:-}] %logger{36} - %msg%n
```
`%X{correlationId:-}` = MDC lookup with empty default.

### ErrorResponse update
```java
public static ErrorResponse of(int status, String error, String message, String path) {
    return new ErrorResponse(
        Instant.now(), status, error, message, path, null,
        MDC.get("correlationId")    // reads thread-local MDC
    );
}
```

## Bugs caught in review

1. **Wrong key in MDC.remove** — User initially wrote `MDC.remove("X-Correlation-Id")` (HTTP header name) instead of `MDC.remove("correlationId")` (MDC key). Compile OK, runtime no cleanup → thread pool pollution. Fixed. Reinforces: use constants for key names to prevent typos.

## Testing performed

1. Register user without header → response includes `X-Correlation-Id: <uuid>` + logs show same UUID in `[brackets]`
2. Register user with custom header `X-Correlation-Id: test-id-xyz` → echoed back, logs show `test-id-xyz`
3. Two separate requests → different UUIDs (no thread pool pollution)
4. Trigger 409 error → response body includes `"correlationId": "<uuid>"` matching response header

## Interview framing

> *"MT23 implements cross-request tracing via MDC + correlation ID propagation. `CorrelationIdFilter` at `HIGHEST_PRECEDENCE` populates MDC before any other filter runs — critical so JWT filter and all downstream logs include the ID. Reads incoming `X-Correlation-Id` to preserve upstream-service tracing chain, generates UUID if missing. Logback's `%X{correlationId:-}` pattern auto-renders MDC in every log line — zero changes to existing `log.info()` calls, pure ambient context. Response includes ID in both header (for frontend tools) and error body (for support tickets). Spring profiles switch between human-readable text (dev) and JSON (prod). Critical trap: MDC cleanup in `finally` — Tomcat thread pool means skipped cleanup leaks context into next request. Use `MDC.remove(key)` not `MDC.clear()` — future filters may set additional MDC keys that shouldn't be wiped."*

## Pending enhancements (not part of MT23)

- `MDC.put("userId", ...)` in JwtAuthenticationFilter happy path (MT16k) — enables user-based log queries
- OpenAPI docs should document the `X-Correlation-Id` header (MT25)
- Metrics with correlationId tag (MT24)

## Next

**MT24** — Micrometer counters + `/actuator/prometheus`. Builds observability layer below logs. Business metrics (login success/failure rate, user registrations) + automatic HTTP metrics.

---

## 🎯 Interview Q&A — Discussion Session (2026-12-05)

Compiled from live teaching session for revision + interview prep.

### Q1: Why `@Component` on CorrelationIdFilter but NOT on JwtAuthenticationFilter?

**Short answer:** Spring Boot has TWO filter registration points — servlet container (via `@Component`) and Spring Security chain (via `addFilterBefore`). Double-registration causes filter to run twice.

**Rule:**
- Security-related filter (needs SecurityContext, part of security flow) → `addFilterBefore` in SecurityConfig, NO `@Component`
- Cross-cutting infrastructure filter (correlation ID, metrics, request logging) → `@Component` + `@Order`, NEVER added in SecurityConfig

**Why CorrelationIdFilter is safe with `@Component`:**
- Needs to run for ALL requests including public endpoints and actuator `/health`
- Must run BEFORE Spring Security filter chain begins (so JWT filter logs include correlationId)
- Doesn't need SecurityContext access
- Only ONE registration point → runs exactly once per request

**Why JwtAuthenticationFilter must NOT use `@Component`:**
- Already added via `.addFilterBefore(...)` in SecurityConfig
- If also marked `@Component`, Spring Boot auto-registers at servlet level
- Double registration = runs twice per request = duplicate DB queries, SecurityContext set twice, performance disaster

**Interview framing:**
> *"Filter registration in Spring Boot has two layers: servlet container (via @Component auto-registration) and Spring Security chain (via HttpSecurity.addFilterBefore). Putting @Component on a filter also added to Spring Security chain causes double-registration — filter runs twice per request. Rule: security filters go in Spring Security chain only (no @Component); cross-cutting infrastructure filters like correlation ID, metrics, logging use @Component at servlet level."*

---

### Q2: What does `@Order(Ordered.HIGHEST_PRECEDENCE)` do?

**Short answer:** Controls which order Spring Boot runs multiple servlet filters. `HIGHEST_PRECEDENCE` = runs FIRST.

**The numeric scale:**
- `Ordered.HIGHEST_PRECEDENCE` = `Integer.MIN_VALUE` = -2,147,483,648
- `Ordered.LOWEST_PRECEDENCE` = `Integer.MAX_VALUE` = +2,147,483,647
- Lower number runs earlier

**Why CorrelationIdFilter needs HIGHEST_PRECEDENCE:**
MDC must be populated BEFORE any other filter logs anything. If CorrelationIdFilter runs after RequestLoggingFilter or JwtAuthenticationFilter, those filters' log lines won't have correlationId → half the logs correlated, half not → debug nightmare.

**Without `@Order`:**
Spring decides order **non-deterministically** — classpath scanning order, bean definition order, alphabetical. Unpredictable. Works today, breaks after Spring Boot upgrade.

**Interview framing:**
> *"@Order controls filter execution sequence. For correlation ID filter: HIGHEST_PRECEDENCE because MDC must be populated before any other filter writes logs. Without explicit ordering, Spring's filter registration is non-deterministic — correct today, broken tomorrow after library upgrade. Explicit > implicit."*

---

### Q3: As a developer, how do I know the correlationId when user reports an issue?

**Three-pronged approach (all three must be in place):**

**Pathway 1: Response error body**
```json
{
  "status": 500,
  "message": "Could not process order",
  "correlationId": "7f3b2c9a-1234-..."
}
```
User sees it on error page, copies into support ticket.

**Pathway 2: Response header**
```
X-Correlation-Id: 7f3b2c9a-1234-...
```
Frontend monitoring (Sentry, Datadog RUM) auto-captures from response headers.

**Pathway 3: Log lines (via MDC)**
Every log line in every service tagged with correlationId → `grep "7f3b2c9a"` across log aggregator returns full request journey.

**Debug workflow:**
1. User shares ID from error page / support ticket
2. Query log aggregator: `correlationId:"7f3b2c9a-..."`
3. All services' logs for this request appear chronologically
4. Spot the ERROR line → root cause identified in minutes

**Fallback (no correlationId available):**
Query by userId + time window: `userId:42 AND @timestamp:[14:40 TO 14:50] AND level:ERROR`.

Requires `MDC.put("userId", ...)` in JwtAuthenticationFilter (planned enhancement).

**Interview framing:**
> *"Correlation ID is useless if debugger can't retrieve it. Three pathways: error response body (user copies to support ticket), response header (frontend monitoring auto-captures), log lines via MDC (grep across aggregator). 20-minute 'what happened' becomes 2-minute grep when all three are wired."*

---

### Q4: How does Spring identify dev vs prod profile?

**Priority hierarchy (first match wins):**

| Priority | Source | Example |
|---|---|---|
| 1 | CLI arg | `java -jar app.jar --spring.profiles.active=prod` |
| 2 | JVM property | `java -Dspring.profiles.active=prod -jar app.jar` |
| 3 | Environment variable | `SPRING_PROFILES_ACTIVE=prod` |
| 4 | application.properties | `spring.profiles.active=X` |
| 5 | Default fallback | `"default"` profile |

**Env var (#3) overrides properties file (#4).**

**Verify:**
```bash
echo $SPRING_PROFILES_ACTIVE          # shell check
# Startup log: "The following 1 profile is active: 'X'"   ← ground truth
```

**Logback `<springProfile name="X,Y">` activates when X or Y matches active profile.**

**`name="dev,default"` pattern:**
- Matches `dev` (explicit) OR `default` (when nothing set)
- Covers developers who forget `spring.profiles.active=dev`

**Trap:** If profile matches nothing (e.g., `staging` set but only `dev,prod` blocks defined), logs silently disappear.

**Interview framing:**
> *"Spring profiles decouple config from environment. Resolution is layered: CLI → JVM → env var → properties → `default`. Highest-priority source wins. In Kubernetes, convention is env var — `SPRING_PROFILES_ACTIVE=prod` injected via deployment config. Logback's `<springProfile>` blocks activate based on resolved profile. Catch: non-matching profile silently disables entire block — mitigation via catch-all `default` profile."*

---

### Q5: Why clean MDC if correlationId is needed across services for tracing?

**The misconception:** "Removing from MDC removes it from the trace."

**Reality:** Two separate concepts.

**Concept A — Correlation ID VALUE:**
- The string `abc-123-def` itself
- Flows across services via HTTP headers, Kafka event metadata
- Lives forever in log files
- NOT touched by `MDC.remove()`

**Concept B — MDC ENTRY:**
- Thread-local storage of that value in current service's memory
- Only exists while request is being processed
- Must be cleaned so thread can serve next unrelated request safely

**What `MDC.remove()` does:**
Clears OUR thread's scratchpad. The correlation ID is already preserved in:
- ✅ Log lines (written to stdout/file before cleanup)
- ✅ Response headers (sent before cleanup)
- ✅ HTTP headers to downstream services (sent before cleanup)
- ✅ Kafka event metadata (published before cleanup)

**Why cleanup is critical — the real reason:**

Scenario: `MDC.put("userId", 42)` in JwtAuthenticationFilter (conditional — only for authenticated requests).

```
Request 1 (authenticated, Alice id=42):
  MDC: {correlationId: abc, userId: 42}
  Response sent, thread back to pool
  Without cleanup: MDC still has userId=42

Request 2 (public /register, JwtFilter SKIPPED):
  CorrelationIdFilter overwrites correlationId=xyz  ✓
  userId NOT touched → stays at 42 (Alice's!)
  Bob's registration logs show "userId=42"  ← SECURITY LEAK
```

**Cross-request data pollution.** Not just confusing — audit/GDPR/security disaster.

**Pattern:** always clean up what you put in MDC. Thread-local hygiene.

**Interview framing:**
> *"MDC cleanup is thread-local hygiene, not data destruction. The correlation ID value is preserved in logs, response headers, and propagated to downstream services. What we clean is the thread's temporary scratchpad — Tomcat's thread pool means one thread serves many unrelated requests. Without cleanup, previous request's MDC entries leak into subsequent request's logs on the same thread. Critical when MDC contains sensitive context like userId or role — cross-request data pollution is a security issue, not just a logging bug. `try/finally` ensures cleanup even on exceptions."*

---

### Q6: Where do logs actually go — file or terminal?

**Current setup: stdout only (terminal).** No file. `ConsoleAppender` writes to stdout.

**Why this is production-correct:**
12-factor app principle #11 (Logs):
> *"A twelve-factor app never concerns itself with routing or storage of its output stream. It should not attempt to write to or manage logfiles. Instead, each running process writes its event stream, unbuffered, to stdout."*

**What happens in production:**

| Environment | Who captures stdout | Where logs end up |
|---|---|---|
| Docker (MT27) | Docker daemon | `/var/lib/docker/containers/<id>/<id>-json.log` |
| Kubernetes (MT38) | Kubelet | `/var/log/pods/<ns>_<pod>/<container>/*.log` |
| Plain VM | systemd / journald | `journalctl -u identity-service` |

In all cases: **log aggregator daemon** (Fluentd/Fluent Bit/Filebeat) reads these files and ships to ELK/Loki/Datadog.

**Why NOT write files from app directly:**
- File permissions management per environment
- Disk quota issues inside containers
- Container restart = clean state (files lost)
- Kubernetes already handles stdout capture natively

**If you want local file for convenience:** Add a dev-only `RollingFileAppender`. Not required.

**Interview framing:**
> *"Our service follows 12-factor app's Logs principle — writes to stdout, doesn't manage files. In dev that's terminal. In containerized production, Docker/Kubelet captures stdout. Log aggregator daemons read container runtime's log files and ship to ELK/Datadog. Keeping app ignorant of log routing is best practice — same binary runs anywhere with consistent log behavior."*

---

### Q7: Why use same JSON format in dev as prod?

**Consistency over cosmetic readability.** Industry split ~50/50 but trend is toward JSON-everywhere.

**Pros of JSON in dev too:**
- Catches "it worked in dev" bugs where JSON parsing breaks in prod
- Same tooling (jq, lnav) works dev + prod
- Prod logs can be replayed locally without reformatting
- One mental model = less cognitive overhead

**Cons:**
- Harder to scan with eyes (verbose, no visual hierarchy)
- IDE console doesn't pretty-print by default

**Mitigation for readability:**
- Pipe through `jq`: `./mvnw spring-boot:run | jq '.'`
- Use `lnav` for interactive log navigation (auto-detects JSON)
- `PrettyPrintingJsonGeneratorDecorator` in Logback (multi-line indented)

**Only difference between dev and prod profiles now:**
- Dev: `com.commerce` logger at DEBUG level (verbose)
- Prod: `com.commerce` logger at INFO level (less noise)

Same format, different verbosity.

**Interview framing:**
> *"Chose JSON logging in both dev and prod for consistency — eliminates 'it works in dev' bugs when JSON parsing breaks in prod. Local pipe through jq gives human-readable output on demand without compromising log format. Only inter-environment difference is log level (DEBUG dev, INFO prod) — same format across environments."*

---

## Key takeaways for interview (MT23)

1. **MDC = SLF4J thread-local map** — Logback renders it via `%X{key}` pattern, zero code coupling
2. **Correlation ID flow:** Reads header or generates UUID → MDC → response header → propagates to downstream via HTTP header → Kafka event metadata
3. **Filter registration:** Security filters via `addFilterBefore`, infrastructure filters via `@Component + @Order`
4. **`@Order(HIGHEST_PRECEDENCE)`:** Ensures correlation ID in MDC BEFORE any other filter logs
5. **`try/finally` + `MDC.remove(key)`:** Thread pool pollution prevention; use `remove(key)` not `clear()` to respect other filters' MDC entries
6. **12-factor logs:** Write to stdout, don't manage files — infrastructure handles routing
7. **Spring profiles:** Env var > properties file; `<springProfile>` blocks activate selectively
8. **Three-pronged correlationId usability:** error body + response header + log aggregator queries
9. **Interview CVE adjacent:** cross-request MDC pollution = security incident, not just confusing logs
