# SmartBuy AI — System Architecture

## Architecture Overview

SmartBuy AI is designed as a **Modular Monolith** prioritizing domain separation, high cohesion, low coupling, and minimal operational overhead.

```mermaid
flowchart TD
    Client["Frontend Client (HTML/CSS/JS)"] -->|"HTTPS / REST (JSON)"| Gateway["Security Filter & Rate Limiter"]
    
    subgraph CoreBackend ["SmartBuy AI Spring Boot Application"]
        Gateway --> Filter["JwtAuthenticationFilter"]
        Filter --> Controller["REST Controllers"]
        
        subgraph Services ["Service Layer"]
            Controller --> AuthService["AuthService & RefreshTokenService"]
            Controller --> CustService["CustomerService"]
            Controller --> ProdService["ProductService & ReviewService"]
            Controller --> CartService["CartService & CouponService"]
            Controller --> OrderService["OrderService & Validator"]
            Controller --> DeliveryService["DeliveryService"]
            Controller --> SupportService["ComplaintService & ChatbotService"]
            Controller --> AnalyticsService["AdminAnalyticsService"]
            
            subgraph RecEngine ["AI Recommendation Engine"]
                RecService["RecommendationService"]
                ContentRec["ContentBasedRecommender"]
                CollabRec["CollaborativeFiltering"]
                Scorer["HybridScorer"]
                Cosine["CosineSimilarity"]
                
                RecService --> ContentRec
                RecService --> CollabRec
                RecService --> Scorer
                ContentRec --> Cosine
            end
            
            Controller --> RecService
            OrderService -.->|"Track Purchase"| RecService
            CustService -.->|"Track Search"| RecService
        end
        
        subgraph Repositories ["Spring Data JPA Repositories"]
            Services --> Repos["Entities & Repositories"]
        end
    end
    
    Repos -->|"HikariCP Pool"| DB[("MySQL 8.0 Database (smartbuy_db)")]
    Services -.->|"Optional Gateway"| Razorpay["Razorpay Gateway (When Configured)"]
```

## Layered Architecture Responsibilities

1. **REST Controller Layer (`com.smartbuy.controller`):**
   - Strictly responsible for HTTP parameter extraction, request payload validation (`@Valid`), security context resolution (`Authentication`), and HTTP status code dispatching.
   - Controllers never perform database queries or contain business logic.
   - Always return unified `ApiResponse<T>`.

2. **Security & Authentication Layer (`com.smartbuy.security`):**
   - Stateless bearer token validation via `JwtAuthenticationFilter`.
   - Access token verification and extraction.
   - Refresh token rotation, revocation, and reuse detection.
   - IP and email rate limiting (`LoginRateLimiter`).

3. **Business Service Layer (`com.smartbuy.service`):**
   - Implements business logic, transaction boundaries (`@Transactional`), price computations (`BigDecimal`), and invariant validations.

4. **Recommendation Subsystem (`com.smartbuy.recommendation`):**
   - Operates as an independent modular component.
   - In-memory feature vector construction and vector cosine similarity.
   - Real-time co-interaction matrix evaluation.
   - Explainable scoring.

5. **Persistence Layer (`com.smartbuy.repository`):**
   - Clean Spring Data JPA interfaces.
   - Native indexing on frequently queried columns (`user_id`, `product_id`, `sku`, `order_number`, `token_hash`).

6. **Database (`MySQL 8.0`):**
   - Normalized relational tables with foreign keys and cascading rules.
   - Migrated through Flyway.
