/**
 * SMARTBUY AI - Homepage Controller
 * Connects to /api/categories, /api/recommendations/personalized,
 * /api/recommendations/trending, and /api/products/search.
 */

const HomePage = {
  init() {
    this.loadCategories();
    this.loadRecommendations();
    this.loadRecentlyViewed();
    this.initLiveSearch();

    window.addEventListener("smartbuy:auth-changed", () => {
      this.loadRecommendations();
    });

    window.addEventListener("smartbuy:recent-views-updated", () => {
      this.loadRecentlyViewed();
    });
  },

  renderMessage(container, message, type = "empty", retryCallback = null) {
    const icon = type === "error" ? "bi-exclamation-circle" : "bi-box";
    container.innerHTML = `
      <div class="home-state" role="${type === "error" ? "alert" : "status"}">
        <i class="bi ${icon}" aria-hidden="true"></i>
        <p>${UIState.escapeHTML(message)}</p>
        ${retryCallback ? '<button class="btn-secondary home-retry" type="button">Try again</button>' : ""}
      </div>
    `;

    if (retryCallback) {
      container.querySelector(".home-retry").addEventListener("click", retryCallback);
    }
  },

  async loadCategories() {
    const container = document.getElementById("categories-grid");
    if (!container) return;

    this.renderMessage(container, "Loading categories...");
    try {
      const categories = await ProductService.getCategories();
      if (!Array.isArray(categories) || categories.length === 0) {
        this.renderMessage(container, "No categories available yet.");
        return;
      }

      container.innerHTML = categories.map(category => {
        if (!category || !category.name) return "";
        const categoryName = UIState.escapeHTML(category.name);
        return `<a class="home-category-link" href="products.html?categoryId=${encodeURIComponent(category.id)}">${categoryName}</a>`;
      }).join("");

      if (!container.innerHTML) this.renderMessage(container, "No categories available yet.");
    } catch (err) {
      const msg = err && (err.isServiceUnavailable || (window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED))
        ? err.message
        : "Categories are temporarily unavailable.";
      this.renderMessage(container, msg, "error", () => this.loadCategories());
    }
  },

  async loadRecommendations() {
    const container = document.getElementById("ai-recommendations-grid");
    if (!container) return;

    this.renderMessage(container, "Loading recommendations...");
    try {
      let products = [];
      let isPersonalized = false;

      if (window.AuthService && AuthService.isAuthenticated()) {
        const res = await RecommendationService.getPersonalizedRecommendations(8);
        products = Array.isArray(res.items) ? res.items : [];
        isPersonalized = products.length > 0;
      }

      // Cold-start / guest fallback: real backend trending endpoint (never hardcoded products)
      if (products.length === 0) {
        products = await RecommendationService.getTrendingRecommendations(8);
      }

      if (!products || products.length === 0) {
        this.renderMessage(
          container,
          window.AuthService && AuthService.isAuthenticated()
            ? "Browse products or place an order to generate personalized recommendations."
            : "No recommendations are available yet."
        );
        return;
      }

      container.innerHTML = products.map(product => this.renderProductCard(product, isPersonalized ? "HYBRID" : "TRENDING")).join("");

      if (isPersonalized && AuthService.isAuthenticated()) {
        products.slice(0, 4).forEach(p => {
          RecommendationService.recordFeedback(p.id, "HYBRID", "IMPRESSION").catch(() => {});
        });
      }

      container.querySelectorAll("[data-rec-id]").forEach(link => {
        link.addEventListener("click", () => {
          const pid = link.getAttribute("data-rec-id");
          const recType = link.getAttribute("data-rec-type") || "HYBRID";
          if (AuthService && AuthService.isAuthenticated()) {
            RecommendationService.recordInteraction(pid, "REC_CLICK", "home_recommendations").catch(() => {});
            RecommendationService.recordFeedback(pid, recType, "CLICK").catch(() => {});
          }
        });
      });
    } catch (err) {
      const msg = err && (err.isServiceUnavailable || (window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED))
        ? err.message
        : "Recommendations are temporarily unavailable.";
      this.renderMessage(container, msg, "error", () => this.loadRecommendations());
    }
  },

  loadRecentlyViewed() {
    const container = document.getElementById("recently-viewed-grid");
    if (!container) return;

    const products = window.CustomerService ? CustomerService.getRecentlyViewed() : [];
    const displayableProducts = Array.isArray(products)
      ? products.filter(product => product && product.id != null && typeof product.name === "string" && product.name.trim())
      : [];
    if (displayableProducts.length === 0) {
      this.renderMessage(container, "Products you view will appear here.");
      return;
    }

    container.innerHTML = displayableProducts.slice(0, 4).map(product => this.renderProductCard(product)).join("");
  },

  renderProductCard(product, recType = null) {
    const name = UIState.escapeHTML(product.name);
    const image = UIState.safeUrl(product.image || product.primaryImageUrl);
    const hasPrice = product.price !== null && product.price !== undefined
      && product.price !== "" && Number.isFinite(Number(product.price));
    const productUrl = `product-details.html?id=${encodeURIComponent(product.id)}`;
    const explanation = product.explanation ? UIState.escapeHTML(product.explanation) : "";
    const recAttrs = recType ? `data-rec-id="${UIState.escapeHTML(product.id)}" data-rec-type="${UIState.escapeHTML(recType)}"` : "";

    return `
      <article class="product-card home-product-card">
        <a class="home-product-media" href="${productUrl}" aria-label="${name}" ${recAttrs}>
          ${image
            ? `<img src="${UIState.escapeHTML(image)}" alt="${name}" loading="lazy" decoding="async">`
            : '<span class="home-product-image-empty" aria-hidden="true"><i class="bi bi-image"></i></span>'}
        </a>
        <div class="product-card-body">
          <h3 class="product-title"><a href="${productUrl}" ${recAttrs}>${name}</a></h3>
          ${explanation ? `<div style="font-size: 0.78rem; color: #475569; margin-bottom: 0.35rem;"><i class="bi bi-stars text-royal-blue"></i> ${explanation}</div>` : ""}
          ${hasPrice ? `<div class="product-price-row"><span class="current-price">${UIState.formatINR(Number(product.price))}</span></div>` : ""}
        </div>
      </article>
    `;
  },

  initLiveSearch() {
    const searchInput = document.querySelector(".nav-search-input");
    const dropdown = document.querySelector(".search-results-dropdown");
    if (!searchInput || !dropdown) return;

    let debounceTimer = null;
    searchInput.addEventListener("input", () => {
      const query = searchInput.value.trim();
      clearTimeout(debounceTimer);

      if (query.length < 2) {
        dropdown.classList.remove("active");
        dropdown.innerHTML = "";
        return;
      }

      dropdown.innerHTML = '<div class="home-search-message" role="status">Searching products...</div>';
      dropdown.classList.add("active");
      debounceTimer = setTimeout(async () => {
        try {
          const products = await ProductService.searchProducts(query, 5);
          if (!products || products.length === 0) {
            dropdown.innerHTML = '<div class="home-search-message">No products found.</div>';
            return;
          }

          dropdown.innerHTML = products.map(product => {
            const name = UIState.escapeHTML(product.name);
            const price = Number.isFinite(Number(product.price)) ? UIState.formatINR(Number(product.price)) : "";
            const image = UIState.safeUrl(product.image || product.primaryImageUrl);
            return `
              <a class="search-result-item" href="product-details.html?id=${encodeURIComponent(product.id)}">
                ${image ? `<img src="${UIState.escapeHTML(image)}" alt="" class="search-result-thumb" loading="lazy" decoding="async">` : ""}
                <span class="search-result-info">
                  <span class="search-result-name">${name}</span>
                  ${price ? `<span class="search-result-price">${price}</span>` : ""}
                </span>
                <i class="bi bi-chevron-right" aria-hidden="true"></i>
              </a>
            `;
          }).join("");
        } catch {
          dropdown.innerHTML = '<div class="home-search-message" role="alert">Search is temporarily unavailable.</div>';
        }
      }, 350);
    });

    searchInput.addEventListener("keydown", event => {
      if (event.key === "Enter" && searchInput.value.trim()) {
        const q = searchInput.value.trim();
        if (window.CustomerService && AuthService && AuthService.isAuthenticated()) {
          CustomerService.recordSearch(q).catch(() => {});
        }
        window.location.href = `products.html?search=${encodeURIComponent(q)}`;
      }
    });

    document.addEventListener("click", event => {
      if (!event.target.closest(".nav-search-wrapper")) dropdown.classList.remove("active");
    });
  }
};

window.HomePage = HomePage;
