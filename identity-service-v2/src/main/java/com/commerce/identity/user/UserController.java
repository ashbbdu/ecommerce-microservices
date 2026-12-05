package com.commerce.identity.user;

import com.commerce.identity.security.CustomUserDetails;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "User registration, profile, and admin management")
public class UserController {
    private final UserService userService;
    @PostMapping(path = "/register")
    @Operation(
            summary = "Register a new user",
            description = "Creates a new user with ROLE_USER + enabled=false. Admin approval required to activate."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User created, returns UserResponse with Location header"),
            @ApiResponse(responseCode = "409", description = "Email already exists"),
            @ApiResponse(responseCode = "400", description = "Validation failed")
    })
    public ResponseEntity<UserResponse> register (@RequestBody @Valid CreateUserRequest request) {
        UserResponse response = userService.register(request);
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/v1/users/{id}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location).body(response);
//        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/me")
    @Operation(summary = "User Details" , description = "Get the current signed in users detail")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User Details Fetched Successfully !"),
            @ApiResponse(responseCode = "401", description = "Authentication Required")

    })
    public ResponseEntity<UserResponse> login (@AuthenticationPrincipal CustomUserDetails principal) {
        UserResponse response = userService.me(principal);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Approve a pending user — admin only")
    public UserResponse approveUser(@PathVariable Long id) {
        return userService.approve(id);
    }


}
