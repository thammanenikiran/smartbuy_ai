# SmartBuy AI — Recommendation Algorithms & Mathematical Formulation

## 1. Product Feature Vector Representation
Given product $p$, [ContentBasedRecommender.java](src/main/java/com/smartbuy/recommendation/algorithm/ContentBasedRecommender.java) extracts a sparse weighted feature vector $\mathbf{v}(p) \in \mathbb{R}^{d}$:
- **Category:** $w = 3.0$ (`cat:<category>`)
- **Brand:** $w = 2.0$ (`brand:<brand>`)
- **Tags:** $w = 1.5$ per stopword-filtered tag (`tag:<tag>`)
- **Price Tier:** $w = 1.0$ (`price:budget | mid | premium | luxury`)
- **Rating Quality Bucket:** $w = 0.75$ ($\ge 4.5$) or $0.40$ ($\ge 3.8$)
- **Attributes JSON & Name Tokens:** stopword-filtered keyword counts (`word:*`, `attr:*`, capped `desc:*`)

Vectors are cached per `productId` + `updatedAt` timestamp in `RecommendationServiceImpl` with hit/miss telemetry.

---

## 2. Cosine Similarity
For any two vectors $\mathbf{a}, \mathbf{b}$ ([CosineSimilarity.java](src/main/java/com/smartbuy/recommendation/algorithm/CosineSimilarity.java)):
$$\text{cos}(\mathbf{a}, \mathbf{b}) = \frac{\sum_{k} a_k b_k}{\sqrt{\sum_k a_k^2} \cdot \sqrt{\sum_k b_k^2}} \in [0, 1]$$

---

## 3. Recency-Decayed Customer Interaction Weighting
Each logged event $e$ of type $t$ occurring $\Delta d$ days before reference time has decayed weight ([RecommendationScoringConfig.java](src/main/java/com/smartbuy/recommendation/scoring/RecommendationScoringConfig.java)):
$$w_{\text{decayed}}(e) = w_t \cdot \exp(-\lambda \cdot \Delta d), \quad \lambda = 0.02$$
Default configurable interaction weights $w_t$: `VIEW=1.0`, `SEARCH=1.5`, `REC_CLICK=2.0`, `WISHLIST=3.0`, `REVIEW=3.0`, `CART=4.0`, `PURCHASE=5.0`.

User content profile vector:
$$\mathbf{u}_{\text{content}} = \sum_{p \in \mathcal{I}(u)} w_u(p) \cdot \mathbf{v}(p)$$

---

## 4. Blended Collaborative Filtering (User-Based + Item-Based)
1. **User-Based Cosine CF** ([HybridRecommendationCore.java](src/main/java/com/smartbuy/recommendation/algorithm/HybridRecommendationCore.java)):
   For each peer $v \ne u$ with interaction vector $\mathbf{r}_v$ over interacted product IDs:
   $$s_{\text{userCF}}(u, i) = \text{norm}_{[0,1]}\!\left(\sum_{v \ne u,\, \text{cos}(\mathbf{r}_u, \mathbf{r}_v) > 0} \text{cos}(\mathbf{r}_u, \mathbf{r}_v) \cdot r_{v,i}\right)$$
2. **Item-Based Co-Interaction CF** (`findCollaborativeCandidatesForProducts`): normalized co-occurrence weights across products interacted by peer customers.
3. **Blended CF Score:**
   $$S_{\text{CF}}(u, i) = \frac{w_u^{\text{cf}} \cdot s_{\text{userCF}}(u, i) + w_i^{\text{cf}} \cdot s_{\text{itemCF}}(u, i)}{w_u^{\text{cf}} + w_i^{\text{cf}}}, \quad w_u^{\text{cf}} = w_i^{\text{cf}} = 0.50$$

---

## 5. Popularity, Recency & Hybrid Scoring
- **Popularity:** $S_{\text{pop}}(i) = 0.45 \cdot \frac{\ln(1+\text{reviews}_i)}{\ln(1+\max \text{reviews})} + 0.35 \cdot \frac{\text{rating}_i}{5} + 0.20 \cdot \text{norm}(w_{\text{interact}}(i))$
- **Product Recency:** $S_{\text{rec}}(i) = \exp(-0.01 \cdot \text{ageDays}(i))$
- **Hybrid Score:**
  $$S_{\text{hybrid}}(u, i) = w_c \cdot \text{cos}(\mathbf{u}_{\text{content}}, \mathbf{v}(i)) + w_{cf} \cdot S_{\text{CF}}(u, i) + w_p \cdot S_{\text{pop}}(i) + w_r \cdot S_{\text{rec}}(i)$$
  Default weights (`application.properties`): $w_c = 0.40$, $w_{cf} = 0.35$, $w_p = 0.15$, $w_r = 0.10$.

---

## 6. Category Diversity Re-Ranking & Cold-Start Fallback
- **Category Diversity:** Greedy selection penalizing repeated categories inside Top-K:
  $$S_{\text{adj}}(i) = S_{\text{hybrid}}(u, i) - \alpha \cdot 0.25 \cdot \text{selectedCount}(\text{cat}(i)), \quad \alpha = 0.15$$
- **Hard Filtering:** Excludes inactive, archived, out-of-stock (`stock - reserved <= 0`), duplicate, and already-interacted items.
- **Cold-Start:** Matches all configured `preferredCategories` and `preferredBrands` ranked by preference match + rating + log-popularity, falling back to normalized `getTrendingRecommendations` if unset/unmatched.
