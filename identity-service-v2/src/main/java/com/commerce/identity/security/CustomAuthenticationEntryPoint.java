package com.commerce.identity.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

// Problem: Jab user protected endpoint hit karta hai BINA Authorization header ke (ya wrong auth ke saath), Spring ka default behavior confusing hai — 403 empty body
//  deta hai. Semantically galat (should be 401) + no JSON = frontend kya kare?
//
//  Solution: AuthenticationEntryPoint — Spring Security ka ek interface jo sirf tab fire hota hai jab request authenticate hi nahi hui. Matlab anonymous user ne
//  protected URL hit kiya.
@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final SecurityErrorResponseWriter errorResponseWriter;
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException) throws IOException, ServletException {
        errorResponseWriter.write(
                response,
                HttpStatus.UNAUTHORIZED,
                "Authentication Required",
                request.getRequestURI()
        );
    }
}
