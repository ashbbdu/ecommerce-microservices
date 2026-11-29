package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Date;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        if(authHeader == null || authHeader.isBlank()) { // check for public routes like login , register etc
            filterChain.doFilter(request , response);
            return;
        }

        if(!authHeader.startsWith("Bearer ")) {
            errorWriter.write(response ,
                    HttpStatus.UNAUTHORIZED ,
                    "Unsupported Authorization scheme" ,
                    request.getRequestURI()); // if someone is passing Basic etc instead of Bearer
            return;
        }

        String token = authHeader.substring(7).trim();
        if(token.isEmpty()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED , "Empty Bearer token" , request.getRequestURI());
            return;
        }

        // extractSubject(token) parses + verifies the whole JWT in one pass.
        // If the token is expired, jjwt's parseSignedClaims throws ExpiredJwtException
        // from INSIDE extractSubject (via extractClaim → parseSignedClaims).
        // We don't check expiry manually — the library validates signature, format,
        // AND expiration atomically during parse. Catching the specific exception
        // here lets us return a precise "Token Expired" message so the client knows
        // to log in again, instead of a generic "invalid token" response.
        String subject;
        try {
            subject = jwtService.extractSubject(token);
        } catch (ExpiredJwtException ex) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED , "Token Expired" , request.getRequestURI());
            return;
        } catch (JwtException | IllegalArgumentException ex) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }

        if(subject == null || subject.isBlank()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid JWT Subject", request.getRequestURI());
            return;
        }

//        / MT16g — defense against tokens WITHOUT an exp claim.
                // jjwt's parseSignedClaims only throws ExpiredJwtException when exp is PRESENT
                // but in the past. If a token has NO exp claim at all, jjwt lets it through —
                // our MT16d catch never fires. This block closes that gap: every token must
                // carry an expiration, otherwise reject. Protects against future refactor bugs
                // (someone removes .expiration() from issueToken) or externally-issued tokens
                // that forgot to include exp. Non-expiring tokens = permanent compromise if leaked.

//          Any Java method whose return type is a reference type (like Date, String, List) can return null. The method signature says "I return a Date" — it does NOT say "I return a non-null
//  Date." Reference types are nullable by default.
//        What does claims.getExpiration() actually return?
//
//  Looking at jjwt's Claims interface:
//  - If the token HAS an exp claim → returns a Date object.
//  - If the token has NO exp claim at all → returns null.
//  - If exp is present but malformed → jjwt throws during parse (we never reach here).
        Date expiration = jwtService.extractExpiration(token);
        if (expiration == null || expiration.before(new Date())) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Token Expired", request.getRequestURI());
            return;
        }

        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(subject);
        } catch (UsernameNotFoundException ex) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "User not found !", request.getRequestURI());
            return;
        }

        if (!userDetails.isEnabled()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account is disabled", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonLocked()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account is locked", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonExpired()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account is expired", request.getRequestURI());
            return;
        }
        if (!userDetails.isCredentialsNonExpired()) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Credentials have expired", request.getRequestURI());
            return;
        }

        if(!subject.equals(userDetails.getUsername())) {
            errorWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Token subject mismatch", request.getRequestURI());
            return;
        }

//        happy path
//        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
//                userDetails,
//                null,
//                userDetails.getAuthorities()
//        );

//        above one works but it is deprecated
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        userDetails, null, userDetails.getAuthorities()
                );

        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        System.out.println(authentication.getAuthorities() + " Authorities");

        filterChain.doFilter(request , response);
    }
}
