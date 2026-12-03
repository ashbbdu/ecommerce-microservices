package com.commerce.identity.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

//Problem: Jab user authenticated hai (valid token diya) lekin role/permission nahi hai (e.g., ROLE_USER trying admin endpoint), Spring ka default behavior wahi
//  confusing 403 empty body deta hai. Status to correct hai (403) par body empty.
//
//  Solution: AccessDeniedHandler — Spring ka interface jo tab fire hota hai jab user authenticated hai LEKIN authorization fail hua.

@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {
    private final SecurityErrorResponseWriter errorResponseWriter;
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException, ServletException {
        errorResponseWriter.write(
                response,
                HttpStatus.FORBIDDEN,
                "Forbidden , Access Denied",
                request.getRequestURI()
        );
    }
}
