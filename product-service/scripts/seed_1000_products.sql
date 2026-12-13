-- =============================================================
-- Seed 1000 test products for pagination demo
-- Prerequisite: a category exists (ideally "Electronics")
-- Run with: mysql -u root -p catalog < scripts/seed_1000_products.sql
-- =============================================================

-- 1. Ensure a category exists (create "Electronics" if missing)
INSERT INTO categories (name, description, created_at, updated_at)
SELECT 'Electronics', 'Test category for seeding', NOW(6), NOW(6)
WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Electronics');

-- 2. Capture category id into a session variable
SET @cat_id := (SELECT id FROM categories WHERE name = 'Electronics');

-- 3. Bulk insert 1000 products using recursive CTE (MySQL 8+)
INSERT INTO products (name, description, price, category_id, created_at, updated_at)
WITH RECURSIVE nums AS (
    SELECT 1 AS seq
    UNION ALL
    SELECT seq + 1 FROM nums WHERE seq < 1000
)
SELECT
    CONCAT('Product-', LPAD(seq, 5, '0'), '-', UNIX_TIMESTAMP()) AS name,
    CONCAT(
        'Auto-seeded test product #', seq, '. ',
        'This description is deliberately padded to make each product payload heavier for realistic response size testing. ',
        'Lorem ipsum dolor sit amet, consectetur adipiscing elit. ',
        'Phasellus consequat tincidunt ante, eu mollis nisi placerat vel.'
    ) AS description,
    ROUND(100 + RAND() * 99900, 2) AS price,
    @cat_id AS category_id,
    NOW(6) AS created_at,
    NOW(6) AS updated_at
FROM nums;

-- 4. Verify
SELECT COUNT(*) AS total_products FROM products;
SELECT COUNT(*) AS electronics_products FROM products WHERE category_id = @cat_id;
