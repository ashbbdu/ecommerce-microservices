package com.commerce.identity.user;

import com.commerce.identity.security.CustomUserDetails;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class UserController {
    private final UserService userService;

    @PostMapping(path = "register")
    public ResponseEntity<UserResponse> register (@Valid @RequestBody CreateUserRequest request) {
        UserResponse created = userService.register(request);

        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();

//        return ResponseEntity.status(HttpStatus.CREATED).body(created);
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping(path = "/me")
    public ResponseEntity<UserResponse> me (@AuthenticationPrincipal CustomUserDetails principal) {
        UserResponse user = userService.me(principal);
        return ResponseEntity.status(HttpStatus.OK).body(user);
    }


    @PutMapping(path = "/{userId}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> approveUser (@PathVariable Long userId) {
        UserResponse user = userService.approveUser(userId);
        return ResponseEntity.status(HttpStatus.OK).body(user);
    }
}
