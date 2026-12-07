# SmartBuy AI — AI Recommendation Optimization Report

## 1. Phase 1 Audit Findings (Issues Identified in Original Codebase)
1. **Unnormalized Co-Interaction Dot Product Only:** Original collaborative filtering relied solely on raw SQL `SUM(ui1.weight * ui2.weight)`, lacking normalized peer user-based cosine similarity (`sim(u, v)`).
2. **Hardcoded Static Scores:** `getTrendingRecommendations` assigned `0.90` to every product, `getFrequentlyBoughtTogether` assigned `0.95` to every item, and `handleColdStartCustomer` assigned `0.85` while exiting after the first matching category.
3. **Missing Server-Side Behavior Hooks:** Cart additions, wishlist saves, product views, and catalog searches were omitted or inconsistently written to `user_interactions`, and repeated clicks lacked time-window deduplication.
4. **No Recency Decay on Historical Events:** Old interactions carried identical weight to today's browsing/purchases.
5. **No Category Diversity Penalty:** Top-K could saturate with a single category.
6. **Limited Feature Extraction:** `ContentBasedRecommender` ignored `attributesJson`, `description` keywords, rating buckets, and stop-word filtering.
7. **Sparse Observability & Offline Verification:** No chronological offline evaluation framework existed, and Admin AI Analytics lacked recommendation-driven cart conversions, most recommended/clicked products, and offline benchmark status.

---

## 2. Implemented Optimizations
- Centralized behavior tracking in [InteractionTrackingService.java](src/main/java/com/smartbuy/recommendation/service/InteractionTrackingService.java) with configurable weights, exponential recency decay ($\exp(-0.02 \cdot \Delta d)$), 60s dedup on `VIEW`/`SEARCH`/`REC_IMPRESSION`, and automatic 7-day conversion attribution (`CART`, `PURCHASE`) wired into Product view/search, Wishlist, Cart, and Order checkout.
- Extracted shared ranking & CF logic into [HybridRecommendationCore.java](src/main/java/com/smartbuy/recommendation/algorithm/HybridRecommendationCore.java) combining normalized User-Based Cosine CF + Item Co-Interaction CF, enriched [ContentBasedRecommender.java](src/main/java/com/smartbuy/recommendation/algorithm/ContentBasedRecommender.java) vectors, dynamic Trending/FBT/Cold-Start ranking, duplicate filtering, and greedy category diversity re-ranking.
- Extended Admin AI Analytics ([AdminAnalyticsController.java](src/main/java/com/smartbuy/controller/analytics/AdminAnalyticsController.java), [ai-analytics.html](frontend/admin/ai-analytics.html), [admin-dashboard.js](frontend/js/pages/admin-dashboard.js)) and Grafana dashboard ([smartbuy-overview.json](monitoring/grafana/dashboards/smartbuy-overview.json)) with zero-PII metrics (`smartbuy_recommendations_requests_total`, `smartbuy_recommendations_duration_seconds`, `smartbuy_recommendations_failures_total`, `smartbuy_recommendations_cold_start_total`, `smartbuy_recommendations_cache_total`).
