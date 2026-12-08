package com.commerce.identity.user;

import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {
    public UserEntity toEntity (CreateUserRequest request , String hashedPassword) {
        return  UserEntity
                .builder()
                .email(request.email())
                .passwordHash(hashedPassword)
                .firstName(request.firstName())
                .lastName(request.lastName())
                .role(Role.USER)
                .enabled(false)
                .build();


    }

    public UserResponse toResponse (UserEntity entity) {
        return new UserResponse(entity.getId() ,
                entity.getEmail(),
                entity.getFirstName(),
                entity.getLastName(),
                entity.getRole(),
                entity.isEnabled(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public LoginResponse toLoginResponse (String accessToken , String refreshToken , UserEntity response) {
        return new LoginResponse(
                accessToken,
                refreshToken,
                toResponse(response)
        );
    }

}
