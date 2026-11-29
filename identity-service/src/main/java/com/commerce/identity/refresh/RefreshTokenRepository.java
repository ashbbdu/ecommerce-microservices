package com.commerce.identity.refresh;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity , Long> {
    Optional<RefreshTokenEntity> findByTokenHash (String tokenHash);
    @Modifying
    @Query("UPDATE RefreshTokenEntity r "
            + "SET r.revoked = true "
            + "WHERE r.userId = :userId "
            + "AND r.revoked = false")
    int revokeAllActiveForUser(@Param("userId") Long userId);
}


