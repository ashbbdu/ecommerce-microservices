 -- 1. Create categories table
  CREATE TABLE categories (
      id          BIGINT NOT NULL AUTO_INCREMENT,
      name        VARCHAR(100) NOT NULL,
      description VARCHAR(500),
      created_at  DATETIME(6) NOT NULL,
      updated_at  DATETIME(6) NOT NULL,
      CONSTRAINT pk_categories PRIMARY KEY (id),
      CONSTRAINT uk_categories_name UNIQUE (name)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

  -- 2. Seed a default "Uncategorized" category (needed for backfill)
  INSERT INTO categories (name, description, created_at, updated_at)
  VALUES ('Uncategorized', 'Default category for existing products', NOW(6), NOW(6));

  -- 3. Add category_id column to products (nullable initially — can't add NOT NULL to populated table)
  ALTER TABLE products ADD COLUMN category_id BIGINT;

  -- 4. Backfill existing products with the default category
  UPDATE products
  SET category_id = (SELECT id FROM categories WHERE name = 'Uncategorized')
  WHERE category_id IS NULL;

  -- 5. Enforce NOT NULL now that all rows have a value
  ALTER TABLE products MODIFY category_id BIGINT NOT NULL;

  -- 6. Add foreign key constraint
  ALTER TABLE products
  ADD CONSTRAINT fk_products_category
  FOREIGN KEY (category_id) REFERENCES categories(id);