# SmartBuy AI — Algorithm Comparison Report

## 1. Evaluated Strategies
All 4 recommendation modes share the exact same ranking engine ([HybridRecommendationCore.java](src/main/java/com/smartbuy/recommendation/algorithm/HybridRecommendationCore.java)) parameterized solely by weight vector $(w_{\text{content}}, w_{\text{collab}}, w_{\text{pop}}, w_{\text{recency}})$:
1. **Popularity-Based (`POPULARITY`)**: $(0.0, 0.0, 1.0, 0.0)$ — non-personalized global baseline.
2. **Content-Based (`CONTENT_BASED`)**: $(1.0, 0.0, 0.0, 0.0)$ — cosine similarity over product category, brand, tags, price tier, rating quality, and keywords.
3. **Collaborative Filtering (`COLLABORATIVE_FILTERING`)**: $(0.0, 1.0, 0.0, 0.0)$ — recency-weighted user-based peer cosine filtering.
4. **Hybrid (`HYBRID`)**: $(0.40, 0.35, 0.15, 0.10)$ selected on the chronological validation fold.

---

## 2. Comparative Findings (From Chronological Benchmark Harness)
- **Ranking Quality (`NDCG@10`, `MRR`):** On the isolated 12-user / 21-product correctness fixture (`OfflineRecommendationEvaluationTest`), `HYBRID` (`NDCG@10 = 1.0000`, `MRR = 1.0000`) outperformed `POPULARITY` (`NDCG@10 = 0.4343`, `MRR = 0.2000`), `COLLABORATIVE_FILTERING` (`NDCG@10 = 0.6754`, `MRR = 0.6111`), and `CONTENT_BASED` (`NDCG@10 = 0.9465`, `MRR = 1.0000`).
- **Catalogue Coverage & Diversity:** `COLLABORATIVE_FILTERING` (`Coverage = 0.9524`, `Diversity = 0.6676`) and `HYBRID` (`Coverage = 0.9048`, `Diversity = 0.6676`) achieved higher catalog exploration and intra-list variety than global `POPULARITY` (`Coverage = 0.7619`, `Diversity = 0.6473`).
- **Generation Latency:** All four strategies executed in `< 0.10 ms` per user on the benchmark fixture using cached product feature vectors.

---

## 3. Limitations & Next Steps as Real Data Grows
- Live MySQL (`smartbuy_db`) currently has insufficient interaction density (`3` users, `5` interactions) to declare a production-validated accuracy winner; continue monitoring `GET /api/admin/analytics/recommendations/offline` once real customer traffic scales past `>= 5` active multi-item users (ideally `100+` users for statistically significant A/B tuning).
- Future upgrades when catalog > `10,000` SKUs: introduce approximate nearest neighbor vector indexing or nightly precomputed user-item collaborative matrices.
