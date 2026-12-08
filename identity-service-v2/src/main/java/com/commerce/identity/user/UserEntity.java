package com.commerce.identity.user;

import com.commerce.identity.common.BaseEntity;
import com.commerce.identity.security.refresh.RefreshTokenEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.List;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class UserEntity extends BaseEntity {


    @Column(name = "email", nullable = false, length = 100, unique = true)
    private String email;

    @Column(name = "password_hash" , nullable = false , length = 255)
    private String passwordHash;

    @Column(name = "first_name" , nullable = false , length = 100)
    private String firstName;
    @Column(name = "last_name" , nullable = false , length = 100)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Setter
    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @OneToMany(mappedBy = "user")
    private List<RefreshTokenEntity> refreshTokens;

}
