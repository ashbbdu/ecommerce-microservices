CREATE TABLE refresh_tokens (
    id  BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    family_id VARCHAR(36) NOT NULL,
    parent_token_id BIGINT NULL,
    expires_at      DATETIME(6) NOT NULL,
    revoked_at      DATETIME(6) NULL,
    updated_at      DATETIME(6) NOT NULL,
    created_at      DATETIME(6) NOT NULL,


    CONSTRAINT fk_refresh_user       FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_parent     FOREIGN KEY (parent_token_id) REFERENCES refresh_tokens(id) ON DELETE SET NULL,

    INDEX idx_refresh_user           (user_id),
    INDEX idx_refresh_family         (family_id),
    INDEX idx_refresh_expires        (expires_at)


) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;