package com.commerce.identity.common.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
// Controls which order Spring Boot registers multiple servlet filters. HIGHEST_PRECEDENCE makes this filter run FIRST before any other @Component filter.
//
//  ---
//  The problem it solves
//
//  Agar project mein 3-4 filters hai @Component wale:
//
//  @Component
//  public class CorrelationIdFilter { ... }
//
//  @Component
//  public class RequestLoggingFilter { ... }
//
//  @Component
//  public class MetricsFilter { ... }
//
//  Question: Request aane pe kis order mein chalenge?
//
//  Without @Order: Spring decides order non-deterministically — class name alphabetical, bean definition order, classpath scanning order, whatever. Unpredictable.
//
//  With @Order: You explicitly control sequence.
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class CorrelationIdFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String correlationId = request.getHeader("X-Correlation-Id");
        if(correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();

        }

        MDC.put("correlationId" , correlationId);
        response.setHeader("X-Correlation-Id" , correlationId);
        log.info("Incoming request {} {}", request.getMethod(), request.getRequestURI());
        try {
            // 4. Continue filter chain
            filterChain.doFilter(request, response);
        } finally {
            log.info("Completed request {} {} status={}",                                    // ← ADD
                    request.getMethod(), request.getRequestURI(), response.getStatus());
            // 5. CRITICAL — clean up MDC to prevent thread-pool pollution
            //    (Tomcat reuses threads; stale correlationId would leak into next request)
            MDC.remove("correlationId");
        }
    }
}
