package com.commerce.order.security;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthCheckController {

    @GetMapping("/me-check")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    public ResponseEntity<Map<String, String>> meCheck(Authentication authentication) {
        return ResponseEntity.ok(Map.of(
                "subject", authentication.getName(),
                "role", authentication.getAuthorities().iterator().next().getAuthority()
        ));
    }
}
