package com.commerce.identity.common.ratelimit;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Per-IP token-bucket rate limiter for brute-force-sensitive auth endpoints.
 * Runs very early in the servlet chain (right after CorrelationIdFilter) so
 * rate-limited requests are rejected before any JWT validation or controller
 * dispatch wastes CPU. Returns 429 with Retry-After header when limits are hit.
 *
 * Current IP source is request.getRemoteAddr() which is only correct for direct
 * connections; a load-balancer deployment will need X-Forwarded-For parsing with
 * a trusted-proxy allowlist (deferred to Phase 9 operability hardening).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_URI = "/api/v1/auth/login";
    private static final String REGISTER_URI = "/api/v1/users/register";
    private static final String REFRESH_URI = "/api/v1/auth/refresh";

    private final BucketRegistry bucketRegistry;
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        Bucket bucket = selectBucket(request);
        if (bucket == null) {
            filterChain.doFilter(request, response);
            return;
        }

        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            filterChain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = Math.max(1L,
                TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));

        log.warn("Rate limit exceeded for {} on {} (retry after {}s)",
                clientIp(request), request.getRequestURI(), retryAfterSeconds);

        errorResponseWriter.write(
                response,
                HttpStatus.TOO_MANY_REQUESTS,
                "Rate limit exceeded. Try again later.",
                request.getRequestURI()
        );
    }

    private Bucket selectBucket(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return null;
        }

        String uri = request.getRequestURI();
        String ip = clientIp(request);

        return switch (uri) {
            case LOGIN_URI -> bucketRegistry.getLoginBucket(ip);
            case REGISTER_URI -> bucketRegistry.getRegisterBucket(ip);
            case REFRESH_URI -> bucketRegistry.getRefreshBucket(ip);
            default -> null;
        };
    }

    private String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return (remote == null || remote.isBlank()) ? "unknown" : remote;
    }
}
