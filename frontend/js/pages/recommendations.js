/**
 * SMARTBUY AI - AI Recommendations Page Controller
 * Connects strictly to /api/recommendations/personalized and /api/recommendations/trending.
 * Zero mock data or hardcoded products.
 */

const RecommendationsPage = {
  async init() {
    this.syncAuthState();
    await Promise.all([
      this.loadPersonalizedPicks(),
      this.loadTrendingAiPicks()
    ]);

    window.addEventListener("smartbuy:auth-changed", () => {
      this.syncAuthState();
      this.loadPersonalizedPicks();
    });
  },

  syncAuthState() {
    const statusBox = document.getElementById("ai-auth-status-box");
    if (!statusBox) return;

    const user = AuthService.getCurrentUser();
    if (AuthService.isAuthenticated() && user) {
      statusBox.innerHTML = `
        <div class="ai-status-authenticated">
          <i class="bi bi-shield-check text-emerald-400" style="font-size: 1.4rem;"></i>
          <div>
            <div style="font-weight: 700; color: #065F46;">Authenticated as ${UIState.escapeHTML(user.fullName || user.email)}</div>
            <div style="font-size: 0.8rem; color: #047857;">Hybrid recommendation engine active (0.40 Content + 0.35 Collaborative + 0.15 Popularity + 0.10 Recency).</div>
          </div>
        </div>
      `;
    } else {
      statusBox.innerHTML = `
        <div class="ai-status-unauthenticated">
          <div>
            <div style="font-weight: 700; color: #0F172A;">Guest Session Detected</div>
            <div style="font-size: 0.82rem; color: #475569;">Sign in to let the Spring Boot hybrid recommendation engine analyze your browsing, wishlist, and purchase history.</div>
          </div>
          <a href="login.html?redirect=recommendations.html" class="btn-primary" style="padding: 0.5rem 1.25rem; font-size: 0.88rem;">
            <i class="bi bi-box-arrow-in-right"></i> Sign In
          </a>
        </div>
      `;
    }
  },

  async loadPersonalizedPicks() {
    const container = document.getElementById("personalized-recommendations-grid");
    const vectorsContainer = document.getElementById("active-vectors-chips");
    if (!container) return;

    UIState.renderLoadingSkeleton(container, "ai", 4);

    try {
      const res = await RecommendationService.getPersonalizedRecommendations(10);

      if (res.requiresAuth) {
        UIState.renderUnauthorized(container, {
          title: "Personalized Recommendations Locked",
          message: "Sign in to retrieve hybrid AI recommendations computed from your interactions and preferences.",
          loginUrl: "login.html?redirect=recommendations.html",
          isDark: true
        });
        if (vectorsContainer) {
          vectorsContainer.innerHTML = '<span style="font-size: 0.82rem; color: #94A3B8;">Requires authenticated session.</span>';
        }
        return;
      }

      const products = res.items || [];
      if (vectorsContainer) {
        const categories = [...new Set(products.map(p => p.categoryName).filter(Boolean))];
        vectorsContainer.innerHTML = categories.length > 0
          ? categories.map(c => `<span class="pref-chip"><i class="bi bi-check-circle-fill"></i> ${UIState.escapeHTML(c)}</span>`).join("")
          : '<span style="font-size: 0.82rem; color: #94A3B8;">Cold-start / browsing profile active.</span>';
      }

      if (products.length === 0) {
        UIState.renderEmpty(container, {
          title: "No Personalized Recommendations Yet",
          message: "Browse products, add items to your wishlist/cart, or set preferred categories in your profile to receive tailored recommendations.",
          icon: "bi-cpu",
          isDark: true
        });
        return;
      }

      container.innerHTML = products.map(p => this.renderAiProductCard(p)).join("");

      products.slice(0, 6).forEach(p => {
        RecommendationService.recordFeedback(p.id, "HYBRID", "IMPRESSION").catch(() => {});
      });

      container.querySelectorAll("[data-rec-click]").forEach(el => {
        el.addEventListener("click", () => {
          const pid = el.getAttribute("data-rec-click");
          RecommendationService.recordInteraction(pid, "REC_CLICK", "recommendations_page").catch(() => {});
          RecommendationService.recordFeedback(pid, "HYBRID", "CLICK").catch(() => {});
        });
      });
    } catch (error) {
      UIState.renderError(container, {
        title: "Recommendation Engine Unavailable",
        message: error.message || "Unable to reach Spring Boot recommendation endpoints.",
        error,
        isDark: true,
        retryCallback: () => this.loadPersonalizedPicks()
      });
    }
  },

  async loadTrendingAiPicks() {
    const container = document.getElementById("trending-ai-picks-grid");
    if (!container) return;

    UIState.renderLoadingSkeleton(container, "product", 4);

    try {
      const trending = await RecommendationService.getTrendingRecommendations(8);
      if (!trending || trending.length === 0) {
        UIState.renderEmpty(container, {
          title: "No Trending Picks",
          message: "No trending products are currently available in the database."
        });
        return;
      }

      container.innerHTML = trending.map(p => {
        const safeName = UIState.escapeHTML(p.name);
        const safeImg = UIState.safeUrl(p.image || p.primaryImageUrl);
        return `
          <div class="product-card" data-product-id="${UIState.escapeHTML(p.id)}">
            <div class="product-media">
              <span class="badge-trending"><i class="bi bi-fire"></i> Trending</span>
              <a href="product-details.html?id=${encodeURIComponent(p.id)}" style="display: contents;">
                ${safeImg
                  ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" loading="lazy" decoding="async">`
                  : `<div style="height:200px;display:flex;align-items:center;justify-content:center;background:#F8FAFC;color:#94A3B8;font-size:2.5rem;"><i class="bi bi-box-seam"></i></div>`}
              </a>
            </div>
            <div class="product-card-body">
              <span class="product-category-meta">${UIState.escapeHTML(p.categoryName || "Catalog")}</span>
              <h3 class="product-title"><a href="product-details.html?id=${encodeURIComponent(p.id)}">${safeName}</a></h3>
              ${p.explanation ? `<div style="font-size:0.78rem; color:#64748B; margin-bottom:0.4rem;">${UIState.escapeHTML(p.explanation)}</div>` : ""}
              <div class="product-price-row">
                <span class="current-price">${UIState.formatINR(p.price)}</span>
              </div>
              <div class="product-card-actions">
                <button class="btn-add-to-cart" type="button" data-product-id="${UIState.escapeHTML(p.id)}"><i class="bi bi-cart-plus"></i> Add to Cart</button>
              </div>
            </div>
          </div>
        `;
      }).join("");
    } catch (err) {
      UIState.renderError(container, {
        title: "Failed to Load Trending Picks",
        error: err,
        retryCallback: () => this.loadTrendingAiPicks()
      });
    }
  },

  renderAiProductCard(p) {
    const safeName = UIState.escapeHTML(p.name);
    const safeImg = UIState.safeUrl(p.image || p.primaryImageUrl);
    return `
      <div class="ai-product-card" data-product-id="${UIState.escapeHTML(p.id)}">
        <div class="ai-card-media">
          ${p.aiMatchScore ? `<div class="ai-score-pill"><i class="bi bi-stars"></i> ${Number(p.aiMatchScore)}% Match</div>` : ""}
          <a href="product-details.html?id=${encodeURIComponent(p.id)}" data-rec-click="${UIState.escapeHTML(p.id)}" style="display: contents;">
            ${safeImg
              ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" loading="lazy" decoding="async">`
              : `<div style="height:220px;display:flex;align-items:center;justify-content:center;background:#1E293B;color:#94A3B8;font-size:3rem;"><i class="bi bi-box-seam"></i></div>`}
          </a>
        </div>
        <div class="ai-card-body">
          ${p.explanation ? `<div class="ai-reason-box"><i class="bi bi-lightbulb-fill text-amber-300"></i> ${UIState.escapeHTML(p.explanation)}</div>` : ""}
          <h3 class="ai-product-title">
            <a href="product-details.html?id=${encodeURIComponent(p.id)}" data-rec-click="${UIState.escapeHTML(p.id)}">${safeName}</a>
          </h3>
          <div class="ai-price-row">
            <span class="ai-price">${UIState.formatINR(p.price)}</span>
            ${p.originalPrice ? `<span class="original-price" style="color: #94a3b8;">${UIState.formatINR(p.originalPrice)}</span>` : ""}
          </div>
          <button class="btn-ai-add-cart" type="button" data-product-id="${UIState.escapeHTML(p.id)}">
            <i class="bi bi-bag-plus"></i> Add to Cart
          </button>
        </div>
      </div>
    `;
  }
};

window.RecommendationsPage = RecommendationsPage;
