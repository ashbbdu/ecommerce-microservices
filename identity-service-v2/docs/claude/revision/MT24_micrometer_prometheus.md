# MT24 — Micrometer + Prometheus (Hinglish)

> **Status:** ✅ Complete (2026-12-05) — Second MT of Phase 5 (Operability)

## Scope

Observability layer below logs — business metrics (login success/failure, user registered) + automatic HTTP metrics + Prometheus-compatible scrape endpoint.

## Files

- **MODIFY** `pom.xml` — added `spring-boot-starter-actuator` + `micrometer-registry-prometheus` (runtime scope)
- **MODIFY** `application.properties` — exposure config + tags + histogram enable
- **NEW** `common/metrics/AuthMetrics.java` — business metrics bean with 3 counters
- **MODIFY** `security/AuthServiceImpl.java` — increment success/failure counters in login flow
- **MODIFY** `user/UserServiceImpl.java` — increment user-registered counter
- **MODIFY** `security/SecurityConfig.java` — permitAll `/actuator/**` (dev; prod needs restriction)

## Concepts introduced

### 1. **Micrometer — vendor-neutral metrics abstraction**
Same way SLF4J abstracts logging implementations, Micrometer abstracts metrics backends. Code uses generic `MeterRegistry` / `Counter` / `Timer` API; swap Prometheus → Datadog → CloudWatch by changing only dependency.

### 2. **Prometheus pull-based model**
App exposes `/actuator/prometheus` text endpoint. Prometheus server scrapes periodically (default 15s). App never blocks on network calls for metrics — decoupled from service performance.

### 3. **RED method — industry standard microservice metrics**
- **R** — Rate (requests/second)
- **E** — Errors (failed requests/second)
- **D** — Duration (p50, p95, p99 latency percentiles)

Covered automatically by `http.server.requests` timer (auto-generated) plus business-specific counters.

### 4. **Three metric primitives used**
- **Counter** — monotonically increasing (`auth.login.success`, `auth.login.failure`, `auth.user.registered`)
- **Timer** — duration + count distributions (`http.server.requests` auto-generated)
- **Gauge** — snapshot values (not used in MT24; JVM metrics use it automatically for memory/threads)

### 5. **Pre-registration pattern**
Counters built once in constructor, cached as `private final` fields. Hot path (`increment()`) = O(1) atomic operation, zero allocation.

**Anti-pattern:** `meterRegistry.counter("name").increment()` per request = per-call lookup overhead.

### 6. **Tag-based dimensions** (basic use here, deeper in future MTs)
Tags like `application="identity-service"` allow Prometheus to filter/aggregate across services. Added globally via `management.metrics.tags.application` property.

### 7. **Cardinality trap**
Never put high-cardinality values (user IDs, request IDs, emails) as tags. Prometheus stores each unique tag combination as separate time-series — explodes memory at scale. Use low-cardinality dimensions (role, status, HTTP method).

### 8. **Counter reset behavior**
In-memory counters reset on app restart. Prometheus's time-series DB persists history; `rate()` / `increase()` functions auto-detect restart counter drops and handle correctly. Trade-off: max ~15 seconds of events lost on crash (between last scrape and shutdown). Acceptable for metric use cases, not for audit-grade accuracy.

## Code highlights

### AuthMetrics.java
```java
@Component
public class AuthMetrics {
    private final Counter loginSuccessCounter;
    private final Counter loginFailureCounter;
    private final Counter userRegisteredCounter;

    public AuthMetrics(MeterRegistry meterRegistry) {
        this.loginSuccessCounter = Counter.builder("auth.login.success")
                .description("Successful login attempts")
                .register(meterRegistry);
        this.loginFailureCounter = Counter.builder("auth.login.failure")
                .description("Failed login attempts")
                .register(meterRegistry);
        this.userRegisteredCounter = Counter.builder("auth.user.registered")
                .description("Users registered")
                .register(meterRegistry);
    }
    // increment methods...
}
```

### application.properties
```properties
management.endpoints.web.exposure.include=health,info,prometheus,metrics,loggers,env
management.endpoint.health.show-details=always
management.metrics.tags.application=${spring.application.name}
management.metrics.distribution.percentiles-histogram.http.server.requests=true
management.metrics.distribution.percentiles.http.server.requests=0.5,0.95,0.99
```

### AuthServiceImpl login flow
```java
try {
    Authentication auth = authenticationManager.authenticate(...);
    CustomUserDetails user = (CustomUserDetails) auth.getPrincipal();
    String accessToken = jwtService.issueToken(user);
    authMetrics.incrementLoginSuccess();    // after success
    return userMapper.toLoginResponse(accessToken, user.getUser());
} catch (AuthenticationException e) {
    authMetrics.incrementLoginFailure();    // before re-throw
    throw e;
}
```

## Bugs caught in review

### Bug 1 — Actuator endpoint returned 500 with `NoResourceFoundException`
**Root cause:** `management.endpoints.web.exposure.include` missing from `application.properties`. Default exposes only `/health` + `/info`. Request to `/actuator/prometheus` → no handler → Spring MVC fallback to static resource → not found → `NoResourceFoundException` → `Exception.class` global handler → 500.

**Fix:** Added exposure property with `prometheus,metrics,loggers,env,health,info`.

**Lesson:** Spring Boot Actuator endpoints are opt-in by config, not just dependency. Deliberate security default. Each endpoint exposure = conscious decision.

### Bug 2 — `auth.login.success` counter stuck at 0
**Root cause:** `incrementLoginSuccess()` missing from success path in `AuthServiceImpl.login()`. Only failure counter was wired. Logins succeeding but counter never called.

**Fix:** Added `authMetrics.incrementLoginSuccess()` line before `return` in try block.

**Lesson:** Metrics instrumentation is explicit — just declaring counter doesn't auto-track. Easy to forget in large services.

### Bug 3 — Spring Security blocking `/actuator/**`
**Root cause:** Original SecurityConfig permitted only `/actuator/health`. Other actuator endpoints fell to `anyRequest().authenticated()` → 401.

**Fix:** Changed permitAll to `/actuator/**` wildcard.

**Prod note:** Keep this permissive only in dev. Production needs basic auth / IP whitelist / VPN-only access on actuator endpoints (some expose sensitive data like `/env`, `/configprops`).

## Testing performed

| Test | Result |
|---|---|
| `GET /actuator/prometheus` → returns Prometheus text format | ✅ |
| `GET /actuator/metrics/auth.login.success` → JSON with counter | ✅ |
| 3 successful logins → `auth_login_success_total = 3.0` | ✅ |
| Failed login → `auth_login_failure_total = 1.0` | ✅ |
| New user register → `auth_user_registered_total` increments | ✅ |
| `http_server_requests_seconds_count` per URI/method/status | ✅ |
| Quantile lines present (`quantile="0.5"`, `0.95`, `0.99`) | ✅ |

## Metrics now exposed

### Business (manual)
- `auth.login.success` — Counter
- `auth.login.failure` — Counter
- `auth.user.registered` — Counter

### HTTP (automatic)
- `http.server.requests` — Timer with tags: `uri`, `method`, `status`, `exception`, `application`
- Percentiles: p50, p95, p99

### JVM (automatic)
- `jvm.memory.used/committed/max` per heap area
- `jvm.threads.live/daemon/peak`
- `jvm.gc.pause` / `jvm.gc.memory.allocated`
- `system.cpu.usage`
- `process.uptime`

## Interview framing

> *"MT24 wires observability layer below logs via Micrometer + Prometheus. Micrometer is vendor-neutral — same API for Prometheus, Datadog, CloudWatch. Three primitives: Counter for monotonic counts, Timer for duration distributions, Gauge for snapshots. Pre-registered Counters in `AuthMetrics` bean avoid per-request lookup overhead — hot path is O(1) atomic. Spring Boot Actuator exposes `/actuator/prometheus` scraped by Prometheus server every 15s — pull-based, decoupled from app performance. The RED method — Rate, Errors, Duration — covered automatically by auto-generated `http.server.requests` timer plus business-specific counters. Histogram percentiles config enables `histogram_quantile()` queries for p95/p99. Critical architectural concept: metric cardinality — never use high-cardinality values (user IDs, request IDs) as tags; Prometheus memory explodes. Use low-cardinality dimensions (role, status, method). For audit-grade event tracking, use logs; metrics are deliberately approximate. Integration with MT23: metrics tell HOW MUCH, logs tell WHO/WHAT — together form observability. Counter reset on restart is expected — Prometheus's time-series DB persists history via rate()/increase() functions that handle restarts transparently. Loss window ~15s of events between last scrape and crash is acceptable for metrics use case."*

## Pending enhancements (not MT24 scope)

- Tag login failure counter with `reason` (bad_credentials/disabled/locked) for attack pattern detection
- Add `@Timed` on specific service methods for custom timing
- Restrict actuator endpoints in prod via Spring Security + separate auth
- Grafana dashboards + Prometheus server setup (Phase 9 MT34)
- Alert rules on metrics (brute force detection: `rate(auth_login_failure_total[5m]) > 100`)

## Next

**MT25** — OpenAPI / Swagger. API-as-product mindset. `springdoc-openapi` auto-generates OpenAPI 3.0 spec from controllers; `/swagger-ui.html` interactive playground. Bearer scheme declaration for Swagger UI auth button.
