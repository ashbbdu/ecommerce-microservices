CREATE TABLE products (
id BIGINT NOT NULL AUTO_INCREMENT,
name VARCHAR(255) NOT NULL,
description TEXT,
price DECIMAL(10, 2) NOT NULL,
category VARCHAR(100) NOT NULL,
created_at DATETIME(6) NOT NULL,
updated_at DATETIME(6) NOT NULL,
CONSTRAINT pk_products PRIMARY KEY (id),
CONSTRAINT uk_products_name UNIQUE (name),
INDEX idx_products_category (category)
) ENGINE = InnoDB
DEFAULT CHARACTER SET utf8mb4
COLLATE = utf8mb4_unicode_ci;