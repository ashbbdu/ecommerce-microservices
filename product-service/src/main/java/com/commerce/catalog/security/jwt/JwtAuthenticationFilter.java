package com.commerce.catalog.security.jwt;

import com.commerce.catalog.security.SecurityErrorResponseWriter;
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
import java.util.ArrayList;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final SecurityErrorResponseWriter errorResponseWriter;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if(authHeader == null || authHeader.isBlank()) {
            filterChain.doFilter(request , response);
            return;
        }

        if(!authHeader.startsWith("Bearer ")) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Unsupported Authorization scheme",
                    request.getRequestURI()
            );
            return;
        }

        String token = authHeader.substring(7).trim();
        if(token.isEmpty()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Empty bearer token",
                    request.getRequestURI()
            );
            return;
        }

        Claims claims;
        try {
          claims =  jwtService.parseAndVerify(token);
        } catch (ExpiredJwtException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token Expired",
                    request.getRequestURI()
            );
            return;
        } catch (SignatureException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Signature",
                    request.getRequestURI()
            );
            return;
        } catch (IncorrectClaimException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Token Claim",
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

        String subject =  claims.getSubject();
        if(subject == null || subject.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token missing subject",
                    request.getRequestURI()
            );
            return;
        }
        String role = (String) claims.get("role");
        if(role == null || role.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token missing role claim",
                    request.getRequestURI()
            );
            return;
        }

        List<SimpleGrantedAuthority> authorities =  List.of(new SimpleGrantedAuthority(role));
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
