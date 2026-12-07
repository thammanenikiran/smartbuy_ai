# SmartBuy AI — Recommendation Evaluation Report (Offline & Online)

## 1. Distinction Between Offline Relevance & Online Engagement
- **Offline Relevance Metrics** ([OfflineRecommendationEvaluator.java](src/main/java/com/smartbuy/recommendation/evaluation/OfflineRecommendationEvaluator.java)) evaluate historical ranking quality using chronological Train (~60%) / Validation (~20%) / Test (~20%) splits **strictly without future-data leakage** (`Precision@5/10`, `Recall@5/10`, `F1@10`, `NDCG@5/10`, `HitRate@10`, `MRR`, `Coverage`, `Diversity`, `Mean Latency`).
- **Online Engagement Metrics** (`GET /api/admin/analytics/recommendations`) measure live customer behavior in `recommendation_feedback` & `user_interactions` (`Impressions`, `Clicks`, `CTR`, `Recommendation-Driven Cart Additions`, `Recommendation-Driven Purchases`, `Click-to-Purchase Conversion Rate`, `Customer Engagement Rate`).

---

## 2. Live Database Evaluation Status (`smartbuy_db`)
Querying the actual local MySQL business database (`smartbuy_db`) showed:
- Total customers/users: `3`
- Total active products: `7`
- Total `user_interactions`: `5`
- Total `recommendation_feedback`: `21`
- Total `orders`: `1`

Because fewer than `5` customers satisfy `>= 4` distinct historical interactions, **`OfflineRecommendationEvaluator.evaluateLiveDatabase()` honestly returns `sufficientData: false`** with an empty comparison array — **zero accuracy percentages are fabricated for production data**.

---

## 3. Isolated Synthetic Correctness Benchmark (Algorithm Validation Only)
> [!IMPORTANT]
> The metrics below were measured in [OfflineRecommendationEvaluationTest.java](src/test/java/com/smartbuy/recommendation/OfflineRecommendationEvaluationTest.java) using an **isolated 12-user / 21-product synthetic dataset** solely to verify mathematical correctness, chronological splitting, validation tuning, and pipeline behavior — **not** real SmartBuy customer accuracy.

Validation grid search (`NDCG@10` objective) selected weights `content=0.40, collaborative=0.35, popularity=0.15, recency=0.10`. Held-out test split results:

| Algorithm | P@5 | P@10 | R@5 | R@10 | F1@10 | NDCG@5 | NDCG@10 | Hit@10 | MRR | Coverage | Diversity | Latency (ms) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| `POPULARITY` | `0.2000` | `0.2000` | `0.5000` | `1.0000` | `0.3333` | `0.2372` | `0.4343` | `1.0000` | `0.2000` | `0.7619` | `0.6473` | `0.0890` |
| `CONTENT_BASED` | `0.4000` | `0.2000` | `1.0000` | `1.0000` | `0.3333` | `0.9465` | `0.9465` | `1.0000` | `1.0000` | `0.9048` | `0.6658` | `0.0905` |
| `COLLABORATIVE_FILTERING` | `0.3333` | `0.2000` | `0.8333` | `1.0000` | `0.3333` | `0.6026` | `0.6754` | `1.0000` | `0.6111` | `0.9524` | `0.6676` | `0.0759` |
| `HYBRID` | `0.4000` | `0.2000` | `1.0000` | `1.0000` | `0.3333` | `1.0000` | `1.0000` | `1.0000` | `1.0000` | `0.9048` | `0.6676` | `0.0904` |
