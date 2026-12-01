package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorResponseWriter;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

//         Trigger condition: request has NO Authorization header (null) or header value is empty/whitespace.
//
//  3 things happen in order:
//
//  1. filterChain.doFilter(request, response) — hand request to NEXT filter in Spring Security's chain. Our filter steps out of the way.
//  2. return — exit our doFilterInternal method. Prevents any code below (MT16b-k branches) from running for this request.
//  3. Downstream: rest of filter chain runs → AnonymousAuthenticationFilter marks user as ANONYMOUS → AuthorizationFilter checks URL rules:
//    - If URL matches permitAll (e.g., /register) → request reaches DispatcherServlet → controller runs → 2xx response
//    - If URL needs auth (e.g., /users/42) → anonymous principal fails authenticated() → 403 response
//
//  Our filter's job here: "No token present. Not my problem. Let the rest of the chain decide." Pass-through for public endpoints, authorization layer handles
//  protection for secured ones.
        String authHeader = request.getHeader("Authorization");
        if(authHeader == null || authHeader.isBlank()) {
            filterChain.doFilter(request , response);
            return;
        }

        // Non-Bearer scheme → 401 (we only accept Bearer JWTs)
        if(!authHeader.startsWith("Bearer ")) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Unsupported Authorization scheme",
                    request.getRequestURI()
            );
            return;
        }
        filterChain.doFilter(request , response);
    }
}
