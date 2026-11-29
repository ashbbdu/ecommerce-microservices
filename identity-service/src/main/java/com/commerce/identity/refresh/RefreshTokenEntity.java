package com.commerce.identity.refresh;

import com.commerce.identity.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class RefreshTokenEntity extends BaseEntity {
    @Column(name = "user_id" , nullable = false)
    private Long userId;

    @Column(name = "token_hash" , nullable = false , unique = true , length = 255)
    private String tokenHash;

    @Column(name = "expires_at" , nullable = false)
    private Instant expiredAt;

    @Setter
    @Column(name = "revoked" , nullable = false)
    private boolean revoked;

}


