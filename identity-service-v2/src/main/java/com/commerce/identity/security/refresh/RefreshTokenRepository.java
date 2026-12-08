package com.commerce.identity.security.refresh;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity , Long> {
    Optional<RefreshTokenEntity> findByTokenHash (String tokenHash);


}
