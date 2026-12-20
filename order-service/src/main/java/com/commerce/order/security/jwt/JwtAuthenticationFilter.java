package com.commerce.order.security.jwt;

import com.commerce.order.security.SecurityErrorResponseWriter;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.IncorrectClaimException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final SecurityErrorResponseWriter errorResponseWriter;
    private final JwtService jwtService;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        if(authHeader == null || authHeader.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

//        String token = authHeader.substring(7).trim();
        log.debug("Extracted Bearer token for {}", request.getRequestURI());
        if(!authHeader.startsWith("Bearer ")) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Unsupported Authorization Scheme",
                    request.getRequestURI()
            );
            return;
        }

//        if someone passes "Bea" instead of Bearer since Bea is smaller than  7 so , it will through StringIndexOutOfBoundsException
        String token = authHeader.substring(7).trim(); // declare token here because / Gate 2 — scheme (implicitly validates length ≥ 7)

        if(token.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Empty Bearer Token",
                    request.getRequestURI()
            );
            return;
        }

        Claims claims;

        try {
            claims = jwtService.parseAndVerify(token);
        } catch (ExpiredJwtException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "JWT Expired",
                    request.getRequestURI()
            );
            return;
        } catch (SignatureException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid JWT signature",
                    request.getRequestURI()
            );
            return;
        } catch (IncorrectClaimException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Claim",
                    request.getRequestURI()
            );
            return;
        } catch (JwtException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Token",
                    request.getRequestURI()
            );
            return;
        } catch (Exception e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Authentication Failed",
                    request.getRequestURI()
            );
            return;
        }

        String subject = claims.getSubject();
        if(subject == null || subject.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token Missing subject",
                    request.getRequestURI()
            );
            return;
        }

        String role = (String) claims.get("role");

        if (role == null || role.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token missing role claims",
                    request.getRequestURI()
            );
            return;
        }

        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                subject,
                null,
                authorities
        );

        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        log.debug("Authenticated subject={} role={}", subject, role);
        filterChain.doFilter(request , response);


    }
}
