-- Orders table
CREATE TABLE orders (
      id BIGINT NOT NULL AUTO_INCREMENT,
      user_email VARCHAR(255) NOT NULL,       -- who placed the order (from JWT subject)
      status VARCHAR(50) NOT NULL,             -- state machine: PENDING, CONFIRMED, SHIPPED, DELIVERED, CANCELLED
      total_amount DECIMAL(12, 2) NOT NULL,    -- order total (BigDecimal pricing)
      created_at DATETIME(6) NOT NULL,
      updated_at DATETIME(6) NOT NULL,
      CONSTRAINT pk_orders PRIMARY KEY (id),
      INDEX idx_orders_user_email (user_email),
      INDEX idx_orders_status (status),
      INDEX idx_orders_created_at (created_at)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

  -- Order items (child of orders)
CREATE TABLE order_items (
      id BIGINT NOT NULL AUTO_INCREMENT,
      order_id BIGINT NOT NULL,
      product_id BIGINT NOT NULL,              -- reference to product-service product (no FK — cross-service)
      product_name VARCHAR(255) NOT NULL,       -- denormalized at order time (snapshot)
      quantity INT NOT NULL,
      unit_price DECIMAL(10, 2) NOT NULL,       -- price at time of order (snapshot)
      subtotal DECIMAL(12, 2) NOT NULL,         -- quantity * unit_price (computed, stored)
      created_at DATETIME(6) NOT NULL,
      updated_at DATETIME(6) NOT NULL,
      CONSTRAINT pk_order_items PRIMARY KEY (id),
      CONSTRAINT fk_order_items_order
          FOREIGN KEY (order_id) REFERENCES orders(id)
          ON DELETE CASCADE,                    -- aggregate cascade (Order deletion → items deleted)
      INDEX idx_order_items_order_id (order_id),
      INDEX idx_order_items_product_id (product_id)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;