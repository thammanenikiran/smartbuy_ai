# SmartBuy AI — Hybrid Recommendation Engine Architecture

## 1. Architectural Overview
The SmartBuy AI recommendation engine is embedded natively within the Java 21 / Spring Boot 3.5 backend (`com.smartbuy.recommendation`), eliminating network hops to an external Python inference service while reading live MySQL 8 entities and emitting low-cardinality Micrometer/Prometheus telemetry.

```
[Storefront / Admin UI]
         │  (REST + JWT / Correlation ID)
         ▼
[RecommendationController & InteractionController]
         │  Timers + Request/Failure Counters (Zero PII)
         ▼
[RecommendationServiceImpl] ◄──► [InteractionTrackingService] (weights, dedup, attribution)
         │
         ├──► [HybridRecommendationCore] (pure ranking + diversity re-rank, shared with evaluator)
         │         ├──► [ContentBasedRecommender] + [CosineSimilarity] (cached feature vectors)
         │         └──► [User-Based & Item-Based CF] (recency-decayed sparse cosine vectors)
         │
         ├──► [OfflineRecommendationEvaluator] (chronological train/val/test split)
         └──► [MySQL 8 Repositories] (user_interactions, recommendation_feedback, browsing_history, search_history, products)
```

---

## 2. Core Data Entities & Endpoints
- **Behavioral Storage:**
  - `user_interactions` ([UserInteraction.java](src/main/java/com/smartbuy/entity/UserInteraction.java)): `VIEW`, `SEARCH`, `REC_IMPRESSION`, `REC_CLICK`, `WISHLIST`, `REVIEW`, `CART`, `PURCHASE` with configurable weights and timestamps.
  - `recommendation_feedback` ([RecommendationFeedback.java](src/main/java/com/smartbuy/entity/RecommendationFeedback.java)): tracks `IMPRESSION`, `CLICK`, `DISMISS`, `CART`, and `PURCHASE` attributions per `recommendationType`.
  - `browsing_history`, `search_history`, `customer_preferences`.
- **Customer REST APIs:**
  - `GET /api/recommendations/personalized?limit=10` (Authenticated)
  - `GET /api/recommendations/similar/{productId}?limit=6` (Public)
  - `GET /api/recommendations/trending?limit=10` (Public)
  - `GET /api/recommendations/frequently-bought-together/{productId}?limit=4` (Public)
  - `POST /api/interactions` (Authenticated)
  - `POST /api/recommendations/feedback` (Authenticated)
- **Administrator Analytics APIs (`ROLE_ADMIN` only):**
  - `GET /api/admin/analytics/recommendations` — Real online engagement metrics, top recommended & clicked products, and insufficient-data indicator.
  - `GET /api/admin/analytics/recommendations/offline` — Live database chronological offline evaluation report.

---

## 3. Privacy, Security & Observability Guardrails
- Personalized tracking and feedback endpoints authenticate strictly via `SecurityContext` (`Authentication.getName()`), preventing one customer from reading or poisoning another customer's interaction history.
- Prometheus/Grafana metrics (`smartbuy_recommendations_*`) use strictly bounded static tags (`endpoint`, `outcome`, `strategy`, `cache`, `result`) — never customer IDs, emails, or search queries.
