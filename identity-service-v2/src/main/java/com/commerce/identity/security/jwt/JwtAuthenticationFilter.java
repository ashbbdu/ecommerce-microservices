package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

        String token = authHeader.substring(7).trim();

        if(token.isEmpty()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Empty Bearer token",
                    request.getRequestURI()
            );
            return;
        }

//          Problem: JWT mein exp claim hoti hai (expiration timestamp). Agar current time exp ke baad hai, token invalid hai — reject karna chahiye.
//
//  Who throws: jwtService.extractSubject(token) internally Jwts.parser().verifyWith(key).build().parseSignedClaims(token) call karta hai. jjwt library automatically
//  exp check karta hai parsing ke dauran. Expired hai to ExpiredJwtException throw karta hai.
//
//  What happens without catch: Exception servlet container tak bubble up karta → generic 500 error → messy response → stack trace leak (security concern + bad UX).
//
//  Why at this stage: JWT validity ka first real check. Subject extraction attempt karte hi sabse important failure mode (expired) handle hona chahiye. Clean 401 with
//  clear message > raw exception.
//
//  What breaks without: Expired tokens pe 500 error aata, stack trace response mein leak hota (production disaster), aur client ko pata nahi chalta ki "refresh token
//  le" vs "login karo".
        String subject;
        try {
            subject = jwtService.extractSubject(token);
        } catch (ExpiredJwtException e) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Token Expired",
                    request.getRequestURI()
            );
            return;

        } catch (JwtException | IllegalArgumentException e) {   // MT16e — catch-all for parse failures
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }
//        upar catch
//        Token Bearer scheme ke saath aaya, non-empty hai, expired bhi nahi hai — lekin structurally/cryptographically broken hai. Sabse common failure modes:
//  1. Malformed JWT — base64 decode fail, not 3-dot segments, corrupt payload (MalformedJwtException)
//  2. Signature mismatch — someone tampered the token OR signed with different key (SignatureException)
//  3. Unsupported algorithm — token header says alg: none ya alg: HS256 jab humara key HS512 ke liye hai (UnsupportedJwtException)
//  4. Null/empty passed to parser internally — defensive catch (IllegalArgumentException)

//        Ye sab bugs ya attacks hain — user ko generic "Invalid Token" dena sahi (specific detail = attacker ko help).



//          Token successfully parsed (signature valid, not expired, well-formed) lekin sub claim null ya blank hai. Defensive check against a well-signed but semantically
//  broken token.

        if(subject == null || subject.isBlank()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid JWT subject",
                    request.getRequestURI()
            );
            return;
        }


//        if there is no expiry in the token , I mean if expiry is missing while creating the token , then it will be handled here
        Date expiration = jwtService.extractExpiration(token);
        if (expiration == null) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Token",
                    request.getRequestURI()
            );
            return;
        }

        UserDetails userDetails;
        try {
           userDetails = userDetailsService.loadUserByUsername(subject);
        } catch (UsernameNotFoundException ex) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "User not found",
                    request.getRequestURI()
            );
            return;
        }



        if (!userDetails.isEnabled()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Account disabled",
                    request.getRequestURI()
            );
            return;
        }

        if (!userDetails.isAccountNonLocked()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Account locked",
                    request.getRequestURI()
            );
            return;
        }

        if (!userDetails.isAccountNonExpired()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Account expired",
                    request.getRequestURI()
            );
            return;
        }

        if (!userDetails.isCredentialsNonExpired()) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Credentials expired",
                    request.getRequestURI()
            );
            return;
        }

        if (!subject.equals(userDetails.getUsername())) {
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    "Invalid principal",
                    request.getRequestURI()
            );
            return;
        }

        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        userDetails,                   // principal
                        null,                           // credentials (null for JWT — no password)
                        userDetails.getAuthorities()   // authorities (ROLE_USER, ROLE_ADMIN, etc.)
                );

        authentication.setDetails(
                new WebAuthenticationDetailsSource().buildDetails(request)
        );



        SecurityContextHolder.getContext().setAuthentication(authentication);


        filterChain.doFilter(request , response);
    }
}
