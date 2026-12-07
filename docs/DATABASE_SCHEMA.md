# SmartBuy AI — Database Schema Specification

## 1. Overview & Database Architecture

SmartBuy AI uses **MySQL 8.0+** as its relational data store (`smartbuy_db`). The relational design enforces referential integrity through foreign key constraints, utilizes explicit indexes on high-cardinality search/filter fields, and enforces business invariants (such as uniqueness of SKU, user emails, and active cart constraints).

Schema migrations are strictly managed using **Flyway** via versioned migration scripts under `src/main/resources/db/migration/`:
- `V1__init_schema.sql` — Baseline normalized relational schema (34 domain tables).
- `V2__performance_indexes.sql` — Composite/covering indexes for catalog filtering, trending, collaborative interactions, order tracking, complaints, shipments, users, and refresh tokens.
- `V3__add_email_verified_column.sql` — Adds `email_verified` tracking column on `users` without modifying existing records.

---

## 2. Entity-Relationship Overview

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : "has"
    USERS ||--o{ ADDRESSES : "owns"
    USERS ||--o| CUSTOMER_PREFERENCES : "configures"
    USERS ||--o{ SEARCH_HISTORIES : "searches"
    USERS ||--o{ BROWSING_HISTORIES : "views"
    USERS ||--o{ USER_INTERACTIONS : "interacts"
    USERS ||--o| WISHLISTS : "owns"
    WISHLISTS ||--o{ WISHLIST_ITEMS : "contains"
    USERS ||--o| CARTS : "owns"
    CARTS ||--o{ CART_ITEMS : "contains"
    USERS ||--o{ ORDERS : "places"
    ORDERS ||--o{ ORDER_ITEMS : "contains"
    ORDERS ||--o{ ORDER_STATUS_HISTORIES : "tracks"
    ORDERS ||--o| SHIPMENTS : "fulfills"
    SHIPMENTS ||--o{ SHIPMENT_TRACKING_EVENTS : "logs"
    ORDERS ||--o{ PAYMENTS : "billed_by"
    PAYMENTS ||--o{ REFUNDS : "refunds"
    ORDERS ||--o{ RETURN_REQUESTS : "requests"
    USERS ||--o{ COMPLAINTS : "files"
    COMPLAINTS ||--o{ COMPLAINT_MESSAGES : "contains"
    USERS ||--o{ CHATBOT_CONVERSATIONS : "chats"
    CHATBOT_CONVERSATIONS ||--o{ CHAT_MESSAGES : "contains"
    
    CATEGORIES ||--o{ CATEGORIES : "parent_of"
    CATEGORIES ||--o{ PRODUCTS : "categorizes"
    BRANDS ||--o{ PRODUCTS : "manufactures"
    PRODUCTS ||--o{ PRODUCT_VARIANTS : "has"
    PRODUCTS ||--o{ PRODUCT_IMAGES : "displays"
    PRODUCTS ||--o{ INVENTORY_MOVEMENTS : "tracks_stock"
    PRODUCTS ||--o{ REVIEWS : "reviewed_in"
    COUPONS ||--o{ COUPON_REDEMPTIONS : "redeemed_in"
    AUDIT_LOGS }o--|| USERS : "audited_action"
```

---

## 3. Detailed Table Specifications

### 3.1. Authentication & User Management

#### `users`
Represents customer and administrative accounts.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Unique user surrogate identifier |
| `email` | `VARCHAR(150)` | `NOT NULL`, `UNIQUE` | User email address (username for login) |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | BCrypt encrypted password hash (cost factor 10) |
| `first_name` | `VARCHAR(80)` | `NOT NULL` | Customer given name |
| `last_name` | `VARCHAR(80)` | `NOT NULL` | Customer surname |
| `phone_number` | `VARCHAR(25)` | `NULLABLE` | Contact telephone number |
| `role` | `VARCHAR(30)` | `NOT NULL` | Security role: `CUSTOMER`, `ADMIN` |
| `status` | `VARCHAR(30)` | `NOT NULL`, Default: `INACTIVE` | Status: `ACTIVE`, `INACTIVE`, `SUSPENDED`, `DELETED` |
| `email_verified` | `BOOLEAN` | `NOT NULL`, Default: `FALSE` | Email verification flag (postponed verification flow) |
| `phone_verified` | `BOOLEAN` | `NOT NULL`, Default: `FALSE` | Phone verification flag |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Timestamp of registration |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | Timestamp of last modification |

- **Indexes**:
  - `uk_users_email` (`email`)
  - `idx_users_role_status` (`role`, `status`)

#### `refresh_tokens`
Cryptographically secure refresh token storage supporting rotation and reuse detection.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Surrogate primary key |
| `user_id` | `BIGINT` | `NOT NULL`, `FK -> users(id)` | Associated user account |
| `token_hash` | `VARCHAR(64)` | `NOT NULL`, `UNIQUE` | Hex-encoded SHA-256 digest of refresh token |
| `expiry_date` | `DATETIME(6)` | `NOT NULL` | Absolute token expiry time |
| `revoked` | `BOOLEAN` | `NOT NULL`, Default: `FALSE` | Token revocation status |
| `replaced_by_hash` | `VARCHAR(64)` | `NULLABLE` | Hash of successor token (tracks token chains) |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Issuance timestamp |

- **Indexes**:
  - `uk_refresh_token_hash` (`token_hash`)
  - `idx_refresh_user_id` (`user_id`)

#### `addresses`
Multiple delivery and billing addresses per customer.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Unique address ID |
| `user_id` | `BIGINT` | `NOT NULL`, `FK -> users(id)` | Owner customer ID |
| `recipient_name` | `VARCHAR(100)` | `NOT NULL` | Name of package recipient |
| `phone_number` | `VARCHAR(25)` | `NOT NULL` | Delivery contact phone number |
| `address_line1` | `VARCHAR(255)` | `NOT NULL` | Street address, building number |
| `address_line2` | `VARCHAR(255)` | `NULLABLE` | Apartment, suite, floor |
| `city` | `VARCHAR(100)` | `NOT NULL` | City or municipality |
| `state` | `VARCHAR(100)` | `NOT NULL` | State, province, or territory |
| `postal_code` | `VARCHAR(20)` | `NOT NULL` | Postal / PIN / ZIP code |
| `country` | `VARCHAR(100)` | `NOT NULL` | Country name |
| `address_type` | `VARCHAR(30)` | `NOT NULL` | `HOME`, `WORK`, `OTHER` |
| `is_default` | `BOOLEAN` | `NOT NULL`, Default: `FALSE` | Default shipping address flag |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Record creation timestamp |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | Record update timestamp |

---

### 3.2. Product Catalog & Inventory

#### `categories`
Hierarchical category tree with self-referencing parent foreign key.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Unique category ID |
| `parent_id` | `BIGINT` | `NULLABLE`, `FK -> categories(id)` | Optional parent category ID |
| `name` | `VARCHAR(100)` | `NOT NULL` | Display name of category |
| `slug` | `VARCHAR(120)` | `NOT NULL`, `UNIQUE` | URL-safe slug identifier |
| `description` | `TEXT` | `NULLABLE` | Category description |
| `image_url` | `VARCHAR(500)` | `NULLABLE` | Category banner/thumbnail URL |
| `active` | `BOOLEAN` | `NOT NULL`, Default: `TRUE` | Category visibility flag |

#### `brands`
Product manufacturing brands.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Brand ID |
| `name` | `VARCHAR(100)` | `NOT NULL`, `UNIQUE` | Brand title |
| `slug` | `VARCHAR(120)` | `NOT NULL`, `UNIQUE` | URL slug |
| `description` | `TEXT` | `NULLABLE` | Brand background & bio |
| `logo_url` | `VARCHAR(500)` | `NULLABLE` | Brand logo URL |
| `active` | `BOOLEAN` | `NOT NULL`, Default: `TRUE` | Brand active flag |

#### `products`
Core product catalog entities with pricing, inventory thresholds, and ratings.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Unique product ID |
| `category_id` | `BIGINT` | `NOT NULL`, `FK -> categories(id)` | Owning category |
| `brand_id` | `BIGINT` | `NOT NULL`, `FK -> brands(id)` | Owning manufacturer |
| `name` | `VARCHAR(255)` | `NOT NULL` | Product title |
| `slug` | `VARCHAR(280)` | `NOT NULL`, `UNIQUE` | SEO / URL slug |
| `sku` | `VARCHAR(100)` | `NOT NULL`, `UNIQUE` | Stock Keeping Unit |
| `description` | `LONGTEXT` | `NOT NULL` | Full HTML/Markdown product description |
| `short_description` | `VARCHAR(500)` | `NULLABLE` | Brief summary card copy |
| `base_price` | `DECIMAL(12,2)` | `NOT NULL` | Catalog standard price |
| `discount_price` | `DECIMAL(12,2)` | `NULLABLE` | Discounted sale price |
| `stock_quantity` | `INT` | `NOT NULL`, Default: `0` | Available warehouse inventory |
| `reserved_stock` | `INT` | `NOT NULL`, Default: `0` | Reserved stock in checkout |
| `low_stock_threshold`| `INT` | `NOT NULL`, Default: `5` | Alert trigger threshold |
| `status` | `VARCHAR(30)` | `NOT NULL`, Default: `DRAFT` | `DRAFT`, `PUBLISHED`, `OUT_OF_STOCK`, `ARCHIVED` |
| `featured` | `BOOLEAN` | `NOT NULL`, Default: `FALSE` | Featured promo showcase |
| `average_rating` | `DOUBLE` | `NOT NULL`, Default: `0.0` | Cached average user star rating |
| `review_count` | `INT` | `NOT NULL`, Default: `0` | Number of verified customer reviews |
| `view_count` | `BIGINT` | `NOT NULL`, Default: `0` | Total view impressions count |
| `sales_count` | `BIGINT` | `NOT NULL`, Default: `0` | Cumulative units purchased |
| `specifications_json` | `JSON` | `NULLABLE` | Dynamic attribute map (RAM, Color, Weight) |
| `version` | `BIGINT` | `NOT NULL`, Default: `0` | Optimistic locking version field |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Creation timestamp |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | Last update timestamp |

- **Indexes**:
  - `idx_prod_category` (`category_id`)
  - `idx_prod_brand` (`brand_id`)
  - `idx_prod_price` (`base_price`, `discount_price`)
  - `idx_prod_status_rating` (`status`, `average_rating`)
  - `idx_prod_created` (`created_at`)

#### `inventory_movements`
Double-entry inventory audit ledger.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Movement ID |
| `product_id` | `BIGINT` | `NOT NULL`, `FK -> products(id)` | Target product |
| `type` | `VARCHAR(30)` | `NOT NULL` | `PURCHASE`, `SALE`, `RETURN`, `ADJUSTMENT`, `RESERVATION` |
| `quantity` | `INT` | `NOT NULL` | Delta quantity (positive or negative) |
| `resulting_stock` | `INT` | `NOT NULL` | Snapshot of inventory after movement |
| `reference_order_id`| `BIGINT` | `NULLABLE` | Associated order ID if applicable |
| `reason` | `VARCHAR(255)` | `NOT NULL` | Business explanation |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Movement timestamp |

---

### 3.3. Shopping Cart & Coupons

#### `carts` & `cart_items`
Persistent multi-session customer shopping basket.

- `carts`: `id`, `user_id` (`UNIQUE`), `coupon_code` (`NULLABLE`), `created_at`, `updated_at`.
- `cart_items`: `id`, `cart_id` (`FK`), `product_id` (`FK`), `variant_id` (`NULLABLE`), `quantity` (`INT > 0`), `created_at`, `updated_at`.
  - Unique constraint: `uk_cart_product_variant (cart_id, product_id, variant_id)`.

#### `coupons` & `coupon_redemptions`
Discount voucher system supporting percentage or fixed reductions with minimum spend criteria.

- `coupons`: `id`, `code` (`UNIQUE`), `discount_type` (`PERCENTAGE`, `FIXED_AMOUNT`), `discount_value` (`DECIMAL(12,2)`), `min_order_amount`, `max_discount_amount`, `usage_limit`, `used_count`, `valid_from`, `valid_until`, `active`.
- `coupon_redemptions`: `id`, `coupon_id` (`FK`), `user_id` (`FK`), `order_id` (`FK`), `discount_applied`, `redeemed_at`.

---

### 3.4. Orders, Payments & Fulfillment

#### `orders`
Immutable customer order with address freezing and monetary breakdown.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Unique Order ID |
| `order_number` | `VARCHAR(40)` | `NOT NULL`, `UNIQUE` | Business identifier (e.g. `ORD-20261130-XYZ`) |
| `user_id` | `BIGINT` | `NOT NULL`, `FK -> users(id)` | Purchasing customer |
| `order_status` | `VARCHAR(30)` | `NOT NULL` | `PENDING_PAYMENT`, `PAYMENT_PROCESSING`, `CONFIRMED`, `SHIPPED`, `DELIVERED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED` |
| `payment_status` | `VARCHAR(30)` | `NOT NULL` | `PENDING`, `AUTHORIZED`, `PAID`, `FAILED`, `REFUNDED` |
| `payment_method` | `VARCHAR(30)` | `NOT NULL` | `CASH_ON_DELIVERY`, `RAZORPAY` |
| `subtotal` | `DECIMAL(12,2)` | `NOT NULL` | Sum of item prices |
| `discount_amount`| `DECIMAL(12,2)` | `NOT NULL`, Default: `0.00` | Discount applied via coupon |
| `shipping_fee` | `DECIMAL(12,2)` | `NOT NULL`, Default: `0.00` | Calculated freight charge |
| `tax_amount` | `DECIMAL(12,2)` | `NOT NULL`, Default: `0.00` | Total applicable taxes |
| `total_amount` | `DECIMAL(12,2)` | `NOT NULL` | Final customer billable charge |
| `coupon_code` | `VARCHAR(50)` | `NULLABLE` | Redeemed coupon identifier |
| `idempotency_key`| `VARCHAR(100)`| `NULLABLE`, `UNIQUE` | Network deduplication key |
| `delivery_address_snapshot`| `JSON`| `NOT NULL` | Immutable frozen JSON snapshot of shipping address |
| `notes` | `VARCHAR(500)` | `NULLABLE` | Special delivery instructions |
| `cancellation_reason`| `VARCHAR(255)`| `NULLABLE` | Explanation if cancelled |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Order placement timestamp |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | Status update timestamp |

#### `order_items`
Frozen item prices and quantities linked to orders.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Item surrogate key |
| `order_id` | `BIGINT` | `NOT NULL`, `FK -> orders(id)` | Owning order |
| `product_id` | `BIGINT` | `NOT NULL`, `FK -> products(id)` | Referencing catalog product |
| `variant_id` | `BIGINT` | `NULLABLE` | Referencing specific variant |
| `product_name` | `VARCHAR(255)` | `NOT NULL` | Frozen product name |
| `product_sku` | `VARCHAR(100)` | `NOT NULL` | Frozen product SKU |
| `unit_price` | `DECIMAL(12,2)` | `NOT NULL` | Frozen unit price at time of purchase |
| `quantity` | `INT` | `NOT NULL` | Ordered unit quantity |
| `total_price` | `DECIMAL(12,2)` | `NOT NULL` | `unit_price * quantity` |

#### `payments` & `refunds`
Financial transactions and gateway references.

- `payments`: `id`, `order_id` (`FK`), `payment_method`, `gateway_payment_id`, `gateway_order_id`, `amount`, `currency`, `status`, `failure_reason`, `created_at`.
- `refunds`: `id`, `payment_id` (`FK`), `order_id` (`FK`), `amount`, `gateway_refund_id`, `status` (`INITIATED`, `PROCESSED`, `FAILED`), `reason`, `created_at`.

#### `shipments` & `shipment_tracking_events`
Fulfillment lifecycle tracking.

- `shipments`: `id`, `order_id` (`FK`, `UNIQUE`), `tracking_number` (`UNIQUE`), `carrier_name`, `status` (`MANIFESTED`, `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED`, `RETURNED`), `estimated_delivery_date`, `actual_delivery_date`, `created_at`, `updated_at`.
- `shipment_tracking_events`: `id`, `shipment_id` (`FK`), `status`, `location`, `description`, `event_time`.

---

### 3.5. AI Recommendation & Interaction Signals

#### `user_interactions`
Explicit behavioral signals used for collaborative filtering, scoring, and training.

| Column | Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PRIMARY KEY`, `AUTO_INCREMENT` | Interaction ID |
| `user_id` | `BIGINT` | `NOT NULL`, `FK -> users(id)` | Acting customer |
| `product_id` | `BIGINT` | `NOT NULL`, `FK -> products(id)` | Target product |
| `interaction_type` | `VARCHAR(40)` | `NOT NULL` | `VIEW`, `ADD_TO_CART`, `REMOVE_FROM_CART`, `WISHLIST`, `PURCHASE` |
| `weight` | `DOUBLE` | `NOT NULL` | Implicit feedback weight (`VIEW=1.0`, `CART=3.0`, `PURCHASE=5.0`) |
| `created_at` | `DATETIME(6)` | `NOT NULL` | Interaction timestamp |

- **Indexes**:
  - `idx_interaction_user` (`user_id`, `created_at`)
  - `idx_interaction_prod` (`product_id`, `interaction_type`)

#### `recommendation_feedback`
Closed-loop evaluation feedback recording whether recommendations were converted.

- `id`, `user_id`, `product_id`, `recommendation_type` (`HYBRID`, `CONTENT_BASED`, `COLLABORATIVE`, `TRENDING`), `action` (`IMPRESSION`, `CLICK`, `PURCHASE`, `DISMISS`), `created_at`.

---

### 3.6. Support, Chatbot & Auditing

- `complaints`: `id`, `user_id`, `order_id` (`NULLABLE`), `ticket_number` (`UNIQUE`), `category`, `subject`, `description`, `status` (`OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`), `priority`, `resolution_notes`, `created_at`, `updated_at`.
- `complaint_messages`: `id`, `complaint_id` (`FK`), `sender_user_id` (`FK`), `sender_role`, `message`, `created_at`.
- `chatbot_conversations`: `id`, `user_id` (`NULLABLE`), `session_id` (`UNIQUE`), `status`, `created_at`, `updated_at`.
- `chat_messages`: `id`, `conversation_id` (`FK`), `sender_type` (`USER`, `BOT`), `message`, `matched_intent`, `created_at`.
- `audit_logs`: `id`, `user_id` (`NULLABLE`), `action`, `resource_type`, `resource_id`, `ip_address`, `details_json`, `timestamp`.
