/**
 * SMARTBUY AI - Hybrid AI Recommendation & Interaction Service
 * Connects strictly to Spring Boot /api/recommendations/* and /api/interactions.
 * Zero simulated recommendations or hardcoded products.
 */

const RecommendationService = {
  normalizeRecommendation(raw) {
    if (!raw || typeof raw !== "object") return null;
    const basePrice = Number(raw.price ?? 0);
    const effective = raw.effectivePrice !== undefined && raw.effectivePrice !== null
      ? Number(raw.effectivePrice)
      : basePrice;
    const score = Number(raw.score ?? 0);
    const matchPct = score > 0 ? Math.min(99, Math.max(1, Math.round(score * 100))) : null;

    return {
      ...raw,
      id: raw.productId ?? raw.id,
      productId: raw.productId ?? raw.id,
      name: raw.name || "",
      category: raw.categoryName || "",
      categoryName: raw.categoryName || "",
      brand: raw.brandName || "",
      brandName: raw.brandName || "",
      price: effective,
      effectivePrice: effective,
      originalPrice: effective < basePrice ? basePrice : null,
      image: raw.primaryImageUrl || "",
      primaryImageUrl: raw.primaryImageUrl || "",
      score,
      aiMatchScore: matchPct,
      explanation: raw.explanation || "",
      aiReason: raw.explanation || ""
    };
  },

  async getPersonalizedRecommendations(limit = 8) {
    if (!window.AuthService || !AuthService.isAuthenticated()) {
      return {
        requiresAuth: true,
        items: [],
        message: "Please sign in to receive personalized hybrid AI recommendations."
      };
    }

    try {
      const list = await ApiService.get(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.PERSONALIZED, { limit });
      const items = (Array.isArray(list) ? list : []).map(r => this.normalizeRecommendation(r)).filter(Boolean);
      return { requiresAuth: false, items };
    } catch (err) {
      if (err && err.isUnauthorized) {
        return {
          requiresAuth: true,
          items: [],
          message: "Please sign in to receive personalized hybrid AI recommendations."
        };
      }
      throw err;
    }
  },

  async getSimilarProducts(productId, limit = 6) {
    if (!productId) throw new Error("Product ID is required.");
    const list = await ApiService.get(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.SIMILAR(productId), { limit });
    return (Array.isArray(list) ? list : []).map(r => this.normalizeRecommendation(r)).filter(Boolean);
  },

  async getTrendingRecommendations(limit = 8) {
    const list = await ApiService.get(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.TRENDING, { limit });
    return (Array.isArray(list) ? list : []).map(r => this.normalizeRecommendation(r)).filter(Boolean);
  },

  async getFrequentlyBoughtTogether(productId, limit = 4) {
    if (!productId) throw new Error("Product ID is required.");
    const list = await ApiService.get(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.FREQUENTLY_BOUGHT_TOGETHER(productId), { limit });
    return (Array.isArray(list) ? list : []).map(r => this.normalizeRecommendation(r)).filter(Boolean);
  },

  /**
   * Records interaction event (VIEW, SEARCH, REC_IMPRESSION, REC_CLICK, WISHLIST, REVIEW, CART, PURCHASE).
   */
  async recordInteraction(productId, interactionType, context = "storefront") {
    if (!window.AuthService || !AuthService.isAuthenticated()) return null;
    if (!productId || !interactionType) return null;
    return await ApiService.post(API_CONFIG.ENDPOINTS.INTERACTIONS.RECORD, {
      productId: Number(productId),
      interactionType,
      context
    });
  },

  /**
   * Records recommendation feedback (IMPRESSION, CLICK, DISMISS, PURCHASE).
   */
  async recordFeedback(productId, recommendationType = "HYBRID", action = "CLICK") {
    if (!window.AuthService || !AuthService.isAuthenticated()) return null;
    if (!productId) return null;
    return await ApiService.post(API_CONFIG.ENDPOINTS.RECOMMENDATIONS.FEEDBACK, {
      productId: Number(productId),
      recommendationType,
      action
    });
  }
};

window.RecommendationService = RecommendationService;
