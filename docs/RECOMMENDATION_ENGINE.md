# SmartBuy AI — Native Java Recommendation Engine Architecture

## 1. Overview & Algorithmic Design

SmartBuy AI implements an in-process **Hybrid Recommendation Engine** written in Java 21 without external Python microservices. All candidate products, customer interactions, preferences, and feedback metrics originate from real MySQL records.

The engine combines:
1. **Content-Based Filtering:** Feature vector modeling across category, brand, tags, price tier, and product title tokens using Cosine Similarity.
2. **Item-Based Collaborative Filtering:** Co-interaction weighting derived from `user_interactions` across users.
3. **Popularity Scoring:** Normalized product review counts (`reviewCount / maxReviews`).
4. **Product Recency Scoring:** Exponential decay based on product creation age (`product.createdAt`).
5. **Cold-Start Fallback:** Customer preference category matching (`customer_preferences`) falling back to trending active catalog items.

---

## 2. Actual Mathematical Formulations (Reconciled with Code)

### 2.1. Product Feature Vector (`ContentBasedRecommender.java`)

Each product is converted into a sparse feature map `Map<String, Double>`:

| Feature Group | Key Pattern | Weight |
| :--- | :--- | :---: |
| Category | `cat:<lowercase_category_name>` | `3.0` |
| Brand | `brand:<lowercase_brand_name>` | `2.0` |
| Tags | `tag:<token>` (split on `,`, `;`, whitespace) | `1.5` |
| Price Bucket | `price:budget` (<500), `price:mid` (<2000), `price:premium` (<10000), `price:luxury` (>=10000) | `1.0` |
| Product Name Words | `word:<token>` (length > 2, summed per occurrence) | `1.0` each |

### 2.2. Cosine Similarity (`CosineSimilarity.java`)

\[
\text{CosineSimilarity}(\mathbf{A}, \mathbf{B}) = \frac{\sum_{k} A_k \cdot B_k}{\sqrt{\sum_{k} A_k^2} \cdot \sqrt{\sum_{k} B_k^2}}
\]

Returns `0.0` if either vector is null, empty, or has zero L2 norm.

### 2.3. Implicit Interaction Weights (`UserInteraction.InteractionType`)

User interaction signals persisted in `user_interactions`:

| Interaction Type | Default Weight | Recorded By |
| :--- | :---: | :--- |
| `VIEW` | `1.0` | `POST /api/interactions` |
| `SEARCH` | `1.5` | `POST /api/interactions` |
| `REC_IMPRESSION` | `0.1` | `POST /api/interactions` |
| `REC_CLICK` | `2.0` | `POST /api/interactions` |
| `WISHLIST` | `3.0` | `POST /api/interactions` |
| `REVIEW` | `3.0` | `POST /api/interactions` |
| `CART` | `4.0` | `POST /api/interactions` |
| `PURCHASE` | `5.0` | `OrderServiceImpl.checkout` (automatic) & `POST /api/interactions` |

*(Note: `ProductServiceImpl.getProductById` records `browsing_history` for authenticated callers; `user_interactions` stores explicit interaction events and automatic order purchases.)*

### 2.4. User Profile Vector & Collaborative Score (`RecommendationServiceImpl.java`)

1. Aggregated user affinity per product is queried via `UserInteractionRepository.findUserProductWeights(user)`:
   \[
   W(u, p) = \sum_{i \in \text{Interactions}(u, p)} w_i
   \]
2. User profile vector:
   \[
   \mathbf{V}_u = \sum_{p \in \text{Interacted}(u)} W(u, p) \cdot \mathbf{V}_p
   \]
3. Collaborative candidates are queried via `UserInteractionRepository.findCollaborativeCandidatesForProducts(...)` and normalized to `[0.0, 1.0]` by dividing by the maximum raw co-interaction score.

### 2.5. Popularity & Product Recency Scoring

- **Popularity Score:**
  \[
  \text{Score}_{\text{Pop}}(P) = \frac{\text{reviewCount}(P)}{\max_{C \in \text{Candidates}} \text{reviewCount}(C)}
  \]
- **Product Recency Score** (guards `null` `createdAt` as `0` days):
  \[
  \text{Score}_{\text{Recency}}(P) = e^{-0.01 \cdot \max(0, \text{daysSinceCreated}(P))}
  \]

### 2.6. Hybrid Weighted Formula (`RecommendationScoringConfig.java`)

\[
\text{FinalScore}(u, C) = 0.40 \cdot \text{ContentSim} + 0.35 \cdot \text{CollabSim} + 0.15 \cdot \text{PopScore} + 0.10 \cdot \text{RecencyScore}
\]

Default weights (configurable via `app.recommendation.weight.*` properties):
- `contentWeight`: `0.40`
- `collaborativeWeight`: `0.35`
- `popularityWeight`: `0.15`
- `recencyWeight`: `0.10`

---

## 3. Endpoints

- `GET /api/recommendations/personalized?limit=10` (Authenticated)
- `GET /api/recommendations/similar/{productId}?limit=6` (Public)
- `GET /api/recommendations/trending?limit=10` (Public)
- `GET /api/recommendations/frequently-bought-together/{productId}?limit=4` (Public)
- `POST /api/recommendations/feedback` (Authenticated — `IMPRESSION`, `CLICK`, `PURCHASE`, `DISMISS`)
- `POST /api/interactions` (Authenticated — records `UserInteraction`)
- `GET /api/admin/analytics/recommendations` (`ROLE_ADMIN` — live CTR & conversion rates from `recommendation_feedback`)
