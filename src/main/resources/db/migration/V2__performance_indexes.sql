-- V2__performance_indexes.sql
-- Composite and covering indexes for high-frequency SmartBuy queries (MySQL 8.0 & H2 compatible)

-- Product catalog filtering and trending queries
CREATE INDEX idx_products_catalog_rating ON products (archived, active, category_id, brand_id, price, average_rating);
CREATE INDEX idx_products_trending ON products (archived, active, review_count, average_rating);

-- Batch image ordering for product DTO mapping
CREATE INDEX idx_product_images_prod_order ON product_images (product_id, display_order);

-- Collaborative filtering & co-purchase lookup optimization
CREATE INDEX idx_interactions_prod_user ON user_interactions (product_id, user_id, weight);
CREATE INDEX idx_order_items_prod_order ON order_items (product_id, order_id);

-- Customer browsing history
CREATE INDEX idx_browsing_user_viewed ON browsing_history (user_id, viewed_at);

-- Customer & admin order tracking and analytics
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at);
CREATE INDEX idx_orders_status_created ON orders (status, created_at);

-- Delivery analytics count-by-status queries
CREATE INDEX idx_shipments_status ON shipments (status);

-- Customer complaint sorting
CREATE INDEX idx_complaints_user_created ON complaints (user_id, created_at);

-- Admin customer analytics count queries
CREATE INDEX idx_users_active_role ON users (active, role);

-- Expired/revoked refresh token cleanup lookups
CREATE INDEX idx_refresh_tokens_expiry_revoked ON refresh_tokens (expiry_date, revoked);
