package com.commerce.identity.user;

import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import org.springframework.stereotype.Component;

@Component // @Component — marks a class as a Spring-managed bean. // Suppose you have a custom utility class that generates a username.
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

    public LoginResponse toLoginResponse (String token , String refreshToken , UserEntity entity) {
        return new LoginResponse(
                token,
                refreshToken,
                toResponse(entity)
        );
    }
}
