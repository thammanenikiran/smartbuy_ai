/**
 * SMARTBUY AI - Product Catalogue & Details Page Controller
 * Connects to /api/products, /api/categories, /api/brands, /api/products/{id}/reviews,
 * /api/recommendations/similar/{id}, /api/recommendations/frequently-bought-together/{id},
 * and /api/interactions.
 */

const ProductsPage = {
  filters: {
    categoryId: "",
    brandId: "",
    search: "",
    minPrice: undefined,
    maxPrice: undefined,
    minRating: undefined,
    sort: "newest",
    inStock: false,
    page: 0,
    size: 9
  },

  initCatalog() {
    this.readUrlParams();
    this.initCategoryFilters();
    this.initBrandFilters();
    this.initFilterEvents();
    this.loadCatalogProducts();
  },

  readUrlParams() {
    const params = new URLSearchParams(window.location.search);
    if (params.get("categoryId")) this.filters.categoryId = params.get("categoryId");
    else if (params.get("category") && /^\d+$/.test(params.get("category"))) {
      this.filters.categoryId = params.get("category");
    }
    if (params.get("brandId")) this.filters.brandId = params.get("brandId");
    if (params.get("search")) this.filters.search = params.get("search");
    if (params.get("sort")) this.filters.sort = params.get("sort");
    if (params.get("page")) this.filters.page = parseInt(params.get("page"), 10) || 0;

    const sortSelect = document.getElementById("sort-select");
    if (sortSelect && this.filters.sort) sortSelect.value = this.filters.sort;

    const searchInput = document.getElementById("catalog-search-input");
    if (searchInput && this.filters.search) searchInput.value = this.filters.search;
  },

  async initCategoryFilters() {
    const list = document.getElementById("sidebar-categories-list");
    if (!list) return;

    try {
      const categories = await ProductService.getCategories();
      if (!categories || categories.length === 0) {
        list.innerHTML = '<div style="font-size: 0.85rem; color: #94A3B8;">No categories registered.</div>';
        return;
      }

      list.innerHTML = `
        <label class="filter-checkbox-item">
          <div>
            <input type="radio" name="cat-filter" value="" ${!this.filters.categoryId ? "checked" : ""}>
            <span>All Categories</span>
          </div>
        </label>
        ${categories.map(cat => `
          <label class="filter-checkbox-item">
            <div>
              <input type="radio" name="cat-filter" value="${UIState.escapeHTML(cat.id)}" ${String(this.filters.categoryId) === String(cat.id) ? "checked" : ""}>
              <span>${UIState.escapeHTML(cat.name)}</span>
            </div>
          </label>
        `).join("")}
      `;

      list.querySelectorAll('input[name="cat-filter"]').forEach(radio => {
        radio.addEventListener("change", (e) => {
          this.filters.categoryId = e.target.value;
          this.filters.page = 0;
          this.updateUrl();
          this.loadCatalogProducts();
        });
      });
    } catch {
      list.innerHTML = '<div style="font-size: 0.82rem; color: #EF4444;">Could not load categories.</div>';
    }
  },

  async initBrandFilters() {
    const select = document.getElementById("filter-brand-select");
    if (!select) return;

    try {
      const brands = await ProductService.getBrands();
      select.innerHTML = `<option value="">All Brands</option>` +
        (brands || []).map(b => `<option value="${UIState.escapeHTML(b.id)}" ${String(this.filters.brandId) === String(b.id) ? "selected" : ""}>${UIState.escapeHTML(b.name)}</option>`).join("");
    } catch {
      select.innerHTML = '<option value="">Brands unavailable</option>';
    }
  },

  initFilterEvents() {
    const sortSelect = document.getElementById("sort-select");
    if (sortSelect) {
      sortSelect.addEventListener("change", (e) => {
        this.filters.sort = e.target.value;
        this.filters.page = 0;
        this.loadCatalogProducts();
      });
    }

    const brandSelect = document.getElementById("filter-brand-select");
    if (brandSelect) {
      brandSelect.addEventListener("change", (e) => {
        this.filters.brandId = e.target.value;
        this.filters.page = 0;
        this.updateUrl();
        this.loadCatalogProducts();
      });
    }

    const catalogSearchInput = document.getElementById("catalog-search-input");
    const catalogSearchBtn = document.getElementById("btn-catalog-search");
    let catalogSearchTimer = null;
    const applyCatalogSearch = () => {
      if (catalogSearchTimer) {
        clearTimeout(catalogSearchTimer);
        catalogSearchTimer = null;
      }
      this.filters.search = catalogSearchInput ? catalogSearchInput.value.trim() : "";
      this.filters.page = 0;
      if (this.filters.search && window.CustomerService && AuthService && AuthService.isAuthenticated()) {
        CustomerService.recordSearch(this.filters.search).catch(() => {});
      }
      this.updateUrl();
      this.loadCatalogProducts();
    };
    if (catalogSearchBtn) catalogSearchBtn.addEventListener("click", applyCatalogSearch);
    if (catalogSearchInput) {
      catalogSearchInput.addEventListener("input", () => {
        if (catalogSearchTimer) clearTimeout(catalogSearchTimer);
        catalogSearchTimer = setTimeout(() => {
          this.filters.search = catalogSearchInput.value.trim();
          this.filters.page = 0;
          this.updateUrl();
          this.loadCatalogProducts();
        }, 350);
      });
      catalogSearchInput.addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
          e.preventDefault();
          applyCatalogSearch();
        }
      });
    }

    const inStockCheck = document.getElementById("filter-in-stock");
    if (inStockCheck) {
      inStockCheck.addEventListener("change", (e) => {
        this.filters.inStock = e.target.checked;
        this.filters.page = 0;
        this.loadCatalogProducts();
      });
    }

    const minInput = document.getElementById("price-min");
    const maxInput = document.getElementById("price-max");
    const applyPriceBtn = document.getElementById("btn-apply-price");
    if (applyPriceBtn) {
      applyPriceBtn.addEventListener("click", () => {
        const minVal = minInput ? parseFloat(minInput.value) : undefined;
        const maxVal = maxInput ? parseFloat(maxInput.value) : undefined;
        this.filters.minPrice = !isNaN(minVal) ? minVal : undefined;
        this.filters.maxPrice = !isNaN(maxVal) ? maxVal : undefined;
        this.filters.page = 0;
        this.loadCatalogProducts();
      });
    }

    const resetBtn = document.getElementById("btn-reset-filters");
    if (resetBtn) {
      resetBtn.addEventListener("click", () => {
        this.filters = {
          categoryId: "",
          brandId: "",
          search: "",
          minPrice: undefined,
          maxPrice: undefined,
          minRating: undefined,
          sort: "newest",
          inStock: false,
          page: 0,
          size: 9
        };
        if (minInput) minInput.value = "";
        if (maxInput) maxInput.value = "";
        if (catalogSearchInput) catalogSearchInput.value = "";
        if (brandSelect) brandSelect.value = "";
        if (sortSelect) sortSelect.value = "newest";
        if (inStockCheck) inStockCheck.checked = false;
        const allRadio = document.querySelector('input[name="cat-filter"][value=""]');
        if (allRadio) allRadio.checked = true;
        this.updateUrl();
        this.loadCatalogProducts();
      });
    }
  },

  async loadCatalogProducts() {
    const container = document.getElementById("catalog-products-grid");
    const countEl = document.getElementById("results-count-val");
    const paginationEl = document.getElementById("catalog-pagination");
    if (!container) return;

    UIState.renderLoadingSkeleton(container, "product", this.filters.size);

    try {
      const pageData = await ProductService.getProducts(this.filters);
      const products = pageData.items || [];
      const total = pageData.totalElements ?? products.length;
      const totalPages = pageData.totalPages ?? 1;

      if (countEl) countEl.textContent = total;

      if (products.length === 0) {
        UIState.renderEmpty(container, {
          title: "No Products Found",
          message: "No products matched your search or filters in the database.",
          actionText: "Reset All Filters",
          actionCallback: () => {
            const resetBtn = document.getElementById("btn-reset-filters");
            if (resetBtn) resetBtn.click();
          }
        });
        if (paginationEl) paginationEl.innerHTML = "";
        return;
      }

      container.innerHTML = products.map(p => this.renderProductCard(p)).join("");
      this.renderPagination(paginationEl, totalPages);
    } catch (error) {
      UIState.renderError(container, {
        title: "Catalogue Unavailable",
        message: "Unable to retrieve products from the Spring Boot API.",
        error,
        retryCallback: () => this.loadCatalogProducts()
      });
      if (paginationEl) paginationEl.innerHTML = "";
    }
  },

  renderProductCard(product) {
    const safeName = UIState.escapeHTML(product.name);
    const safeCategory = UIState.escapeHTML(product.categoryName || product.brandName || "Catalog");
    const safeImg = UIState.safeUrl(product.image || product.primaryImageUrl);
    const formattedPrice = UIState.formatINR(product.price);
    const formattedOriginal = product.originalPrice ? UIState.formatINR(product.originalPrice) : "";
    const discount = Number(product.discountPercent || 0);
    const inStock = product.inStock !== false;

    return `
      <div class="product-card" data-product-id="${UIState.escapeHTML(product.id)}">
        <div class="product-media">
          <div class="badge-stack">
            ${discount > 0 ? `<span class="badge-discount">${discount}% OFF</span>` : ""}
            ${!inStock ? `<span class="badge-trending" style="background:#FEE2E2;color:#DC2626;">Out of Stock</span>` : ""}
          </div>
          <button class="btn-wishlist-toggle" type="button" data-product-id="${UIState.escapeHTML(product.id)}" title="Wishlist">
            <i class="bi bi-heart"></i>
          </button>
          <a href="product-details.html?id=${encodeURIComponent(product.id)}" style="display: contents;">
            ${safeImg
              ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" loading="lazy">`
              : `<div style="height: 200px; display:flex; align-items:center; justify-content:center; background:#F8FAFC; color:#94A3B8; font-size:2.5rem;"><i class="bi bi-box-seam"></i></div>`}
          </a>
        </div>
        <div class="product-card-body">
          <span class="product-category-meta">${safeCategory}</span>
          <h3 class="product-title">
            <a href="product-details.html?id=${encodeURIComponent(product.id)}">${safeName}</a>
          </h3>
          <div class="product-rating-box">
            ${UIState.renderStars(product.rating || 0)}
            <span class="rating-count">(${Number(product.reviewsCount || 0)})</span>
          </div>
          <div class="product-price-row">
            <span class="current-price">${formattedPrice}</span>
            ${formattedOriginal ? `<span class="original-price">${formattedOriginal}</span>` : ""}
          </div>
          <div class="product-card-actions">
            <button class="btn-add-to-cart" type="button" data-product-id="${UIState.escapeHTML(product.id)}" ${inStock ? "" : "disabled"}>
              <i class="bi bi-cart-plus"></i> ${inStock ? "Add to Cart" : "Out of Stock"}
            </button>
            <button class="btn-quick-view" type="button" data-product-id="${UIState.escapeHTML(product.id)}" title="Quick Specs View">
              <i class="bi bi-eye"></i>
            </button>
          </div>
        </div>
      </div>
    `;
  },

  renderPagination(container, totalPages) {
    if (!container || totalPages <= 1) {
      if (container) container.innerHTML = "";
      return;
    }

    const current = this.filters.page;
    let html = `
      <button class="pagination-btn" type="button" ${current === 0 ? "disabled" : ""} id="btn-prev-page">
        <i class="bi bi-chevron-left"></i>
      </button>
    `;

    for (let i = 0; i < totalPages; i++) {
      if (i === 0 || i === totalPages - 1 || (i >= current - 1 && i <= current + 1)) {
        html += `<button class="pagination-btn ${i === current ? "active" : ""}" type="button" data-page="${i}">${i + 1}</button>`;
      }
    }

    html += `
      <button class="pagination-btn" type="button" ${current >= totalPages - 1 ? "disabled" : ""} id="btn-next-page">
        <i class="bi bi-chevron-right"></i>
      </button>
    `;

    container.innerHTML = html;

    container.querySelectorAll(".pagination-btn[data-page]").forEach(btn => {
      btn.addEventListener("click", () => {
        this.filters.page = parseInt(btn.getAttribute("data-page"), 10);
        this.loadCatalogProducts();
        window.scrollTo({ top: 0, behavior: "smooth" });
      });
    });

    const prevBtn = container.querySelector("#btn-prev-page");
    if (prevBtn) {
      prevBtn.addEventListener("click", () => {
        if (this.filters.page > 0) {
          this.filters.page--;
          this.loadCatalogProducts();
          window.scrollTo({ top: 0, behavior: "smooth" });
        }
      });
    }

    const nextBtn = container.querySelector("#btn-next-page");
    if (nextBtn) {
      nextBtn.addEventListener("click", () => {
        if (this.filters.page < totalPages - 1) {
          this.filters.page++;
          this.loadCatalogProducts();
          window.scrollTo({ top: 0, behavior: "smooth" });
        }
      });
    }
  },

  updateUrl() {
    const url = new URL(window.location);
    if (this.filters.categoryId) url.searchParams.set("categoryId", this.filters.categoryId);
    else url.searchParams.delete("categoryId");
    if (this.filters.brandId) url.searchParams.set("brandId", this.filters.brandId);
    else url.searchParams.delete("brandId");
    if (this.filters.search) url.searchParams.set("search", this.filters.search);
    else url.searchParams.delete("search");
    window.history.replaceState({}, "", url);
  },

  /* ========================================================================
     PRODUCT DETAILS PAGE CONTROLLER
     ======================================================================== */
  async initDetails() {
    const container = document.getElementById("product-details-container");
    if (!container) return;

    const params = new URLSearchParams(window.location.search);
    const productId = params.get("id");

    if (!productId) {
      UIState.renderEmpty(container, {
        title: "No Product Specified",
        message: "Please choose a valid product from our catalogue.",
        icon: "bi-question-circle",
        actionText: "Browse Products",
        actionCallback: () => { window.location.href = "products.html"; }
      });
      return;
    }

    container.innerHTML = `
      <div style="padding: 6rem 0; text-align: center;">
        <i class="bi bi-arrow-clockwise spin-icon" style="font-size: 2.5rem; color: #4569E8;"></i>
        <p style="margin-top: 1rem; color: #64748B;">Loading product details from backend...</p>
      </div>
    `;

    try {
      const product = await ProductService.getProductById(productId);
      if (window.CustomerService) {
        CustomerService.recordProductView(product);
      }
      if (window.RecommendationService && AuthService && AuthService.isAuthenticated()) {
        RecommendationService.recordInteraction(product.id, "VIEW", "product_details").catch(() => {});
      }
      this.renderProductDetails(container, product);
      this.loadProductReviews(productId);
      this.loadSimilarProducts(productId);
      this.loadFrequentlyBoughtTogether(productId);
    } catch (error) {
      UIState.renderError(container, {
        title: error.status === 404 ? "Product Not Found" : "Unable to Load Product",
        message: error.status === 404
          ? `Product ID "${productId}" does not exist in the database.`
          : error.message,
        error,
        retryCallback: () => this.initDetails()
      });
    }
  },

  renderProductDetails(container, product) {
    const safeName = UIState.escapeHTML(product.name);
    const safeCat = UIState.escapeHTML(product.categoryName || "Catalog");
    const safeBrand = UIState.escapeHTML(product.brandName || "");
    const formattedPrice = UIState.formatINR(product.price);
    const formattedOriginal = product.originalPrice ? UIState.formatINR(product.originalPrice) : "";
    const discount = Number(product.discountPercent || 0);
    const images = (product.imageUrls && product.imageUrls.length > 0 ? product.imageUrls : [product.image])
      .map(u => UIState.safeUrl(u))
      .filter(Boolean);

    const rawColors = product.specs?.colors || product.specs?.availableColors || product.specs?.Colors;
    const rawSizes = product.specs?.sizes || product.specs?.availableSizes || product.specs?.Sizes;
    const colorOptions = Array.isArray(rawColors)
      ? rawColors
      : (typeof rawColors === "string" ? rawColors.split(",").map(s => s.trim()).filter(Boolean) : []);
    const sizeOptions = Array.isArray(rawSizes)
      ? rawSizes
      : (typeof rawSizes === "string" ? rawSizes.split(",").map(s => s.trim()).filter(Boolean) : []);

    const specsHtml = product.specs && Object.keys(product.specs).length > 0
      ? Object.entries(product.specs).map(([k, v]) => `
        <div class="spec-line">
          <span class="spec-key">${UIState.escapeHTML(k)}</span>
          <span class="spec-val">${UIState.escapeHTML(Array.isArray(v) ? v.join(", ") : v)}</span>
        </div>
      `).join("")
      : '<div style="font-size: 0.85rem; color: #94A3B8;">No structured specifications recorded.</div>';

    const variantSelectorsHtml = (colorOptions.length > 0 || sizeOptions.length > 0) ? `
      <div style="display:flex; flex-direction:column; gap:0.75rem; margin-bottom:1.15rem;">
        ${colorOptions.length > 0 ? `
          <div>
            <div style="font-size:0.8rem; font-weight:600; color:#475569; margin-bottom:0.35rem;">Available Colours</div>
            <div class="variant-pill-row" id="detail-color-selector" style="display:flex; flex-wrap:wrap; gap:0.45rem;">
              ${colorOptions.map((c, i) => `<button type="button" class="variant-choice-pill ${i === 0 ? "active" : ""}" data-variant-type="color" data-variant-val="${UIState.escapeHTML(c)}" style="padding:0.32rem 0.7rem; border:1px solid ${i === 0 ? "#2563EB" : "#CBD5E1"}; background:${i === 0 ? "#EFF6FF" : "#FFFFFF"}; color:${i === 0 ? "#1D4ED8" : "#334155"}; border-radius:999px; font-size:0.78rem; font-weight:600; cursor:pointer;">${UIState.escapeHTML(c)}</button>`).join("")}
            </div>
          </div>
        ` : ""}
        ${sizeOptions.length > 0 ? `
          <div>
            <div style="font-size:0.8rem; font-weight:600; color:#475569; margin-bottom:0.35rem;">Available Sizes</div>
            <div class="variant-pill-row" id="detail-size-selector" style="display:flex; flex-wrap:wrap; gap:0.45rem;">
              ${sizeOptions.map((s, i) => `<button type="button" class="variant-choice-pill ${i === 0 ? "active" : ""}" data-variant-type="size" data-variant-val="${UIState.escapeHTML(s)}" style="padding:0.32rem 0.75rem; border:1px solid ${i === 0 ? "#2563EB" : "#CBD5E1"}; background:${i === 0 ? "#EFF6FF" : "#FFFFFF"}; color:${i === 0 ? "#1D4ED8" : "#334155"}; border-radius:6px; font-size:0.78rem; font-weight:600; cursor:pointer;">${UIState.escapeHTML(s)}</button>`).join("")}
            </div>
          </div>
        ` : ""}
      </div>
    ` : "";

    const inStock = product.inStock !== false && product.availableStock > 0;

    container.innerHTML = `
      <nav class="breadcrumb-nav">
        <a href="index.html">Home</a>
        <i class="bi bi-chevron-right"></i>
        <a href="products.html">Products</a>
        <i class="bi bi-chevron-right"></i>
        <a href="products.html?categoryId=${encodeURIComponent(product.categoryId || "")}">${safeCat}</a>
        <i class="bi bi-chevron-right"></i>
        <span style="color: var(--bg-primary); font-weight: 600;">${safeName}</span>
      </nav>

      <div class="product-details-grid">
        <div class="gallery-container">
          <div class="main-image-viewport">
            ${images[0]
              ? `<img id="main-product-img" src="${UIState.escapeHTML(images[0])}" alt="${safeName}">`
              : `<div style="height: 340px; display:flex; align-items:center; justify-content:center; background:#F8FAFC; color:#94A3B8; font-size:4rem;"><i class="bi bi-box-seam"></i></div>`}
          </div>
          ${images.length > 1 ? `
            <div class="thumbnails-row">
              ${images.map((img, idx) => `
                <img src="${UIState.escapeHTML(img)}" alt="${safeName}" class="thumbnail-tile ${idx === 0 ? "active" : ""}" data-src="${UIState.escapeHTML(img)}">
              `).join("")}
            </div>
          ` : ""}
        </div>

        <div class="product-info-col">
          <div style="display:flex; gap:0.5rem; align-items:center; flex-wrap:wrap; margin-bottom:0.4rem;">
            <span class="details-category-pill">${safeCat}</span>
            ${safeBrand ? `<span class="details-category-pill" style="background:#F1F5F9;color:#334155;">${safeBrand}</span>` : ""}
            <span style="font-size:0.78rem; color:#64748B;">SKU: ${UIState.escapeHTML(product.sku)}</span>
          </div>
          <h1 class="details-product-title">${safeName}</h1>

          <div class="details-meta-row">
            <div class="product-rating-box" style="margin-bottom: 0;">
              ${UIState.renderStars(product.rating || 0)}
              <span class="rating-count">(${Number(product.reviewsCount || 0)} customer reviews)</span>
            </div>
            <div class="stock-status-badge ${inStock ? "in-stock" : "out-of-stock"}">
              <i class="bi ${inStock ? "bi-check-circle-fill" : "bi-x-circle-fill"}"></i>
              <span>${inStock ? `In Stock (${product.availableStock} available)` : "Currently Out of Stock"}</span>
            </div>
          </div>

          <div class="details-price-block">
            <span class="details-current-price">${formattedPrice}</span>
            ${formattedOriginal ? `<span class="details-original-price">${formattedOriginal}</span>` : ""}
            ${discount > 0 ? `<span class="badge-discount" style="font-size: 0.85rem; padding: 0.3rem 0.75rem;">${discount}% OFF</span>` : ""}
          </div>

          <p class="details-description">${UIState.escapeHTML(product.description || "No description provided.")}</p>

          <div class="specs-card">
            <h4 class="specs-title">Technical Specifications</h4>
            <div class="specs-grid">${specsHtml}</div>
          </div>

          ${variantSelectorsHtml}

          <div class="details-actions-row">
            <div class="details-qty-picker">
              <button class="qty-picker-btn" type="button" id="btn-qty-dec"><i class="bi bi-dash"></i></button>
              <span class="qty-picker-val" id="details-qty-val">1</span>
              <button class="qty-picker-btn" type="button" id="btn-qty-inc"><i class="bi bi-plus"></i></button>
            </div>

            <button class="btn-details-add-cart" type="button" id="btn-details-add" ${inStock ? "" : "disabled"}>
              <i class="bi bi-cart-plus"></i> Add to Cart
            </button>
            <button class="btn-details-buy-now" type="button" id="btn-details-buy" ${inStock ? "" : "disabled"}>
              <i class="bi bi-lightning-charge-fill"></i> Buy Now
            </button>
          </div>
        </div>
      </div>

      <!-- Reviews Section -->
      <section style="margin-top: 3.5rem; background:#fff; border:1px solid #E2E8F0; border-radius:var(--radius-lg); padding:2rem;">
        <h2 style="font-family:'Outfit'; font-size:1.5rem; margin-bottom:1.25rem;">Customer Reviews</h2>
        <div id="product-reviews-list"></div>
        <div id="product-review-form-wrap" style="margin-top:1.5rem; border-top:1px solid #E2E8F0; padding-top:1.25rem;"></div>
      </section>

      <!-- Similar Products Recommendations -->
      <section style="margin-top: 3.5rem;">
        <div class="section-header" style="text-align: left; margin-bottom: 1.5rem;">
          <h2 class="section-title" style="font-size: 1.65rem;">Similar Products (Content-Based AI)</h2>
          <p class="section-subtitle" style="margin: 0;">Computed via vector cosine similarity across product features.</p>
        </div>
        <div class="products-grid" id="similar-products-grid"></div>
      </section>

      <!-- Frequently Bought Together -->
      <section style="margin-top: 3.5rem;">
        <div class="section-header" style="text-align: left; margin-bottom: 1.5rem;">
          <h2 class="section-title" style="font-size: 1.65rem;">Frequently Bought Together</h2>
          <p class="section-subtitle" style="margin: 0;">Co-purchase collaborative recommendations from order history.</p>
        </div>
        <div class="products-grid" id="fbt-products-grid"></div>
      </section>
    `;

    const mainImg = document.getElementById("main-product-img");
    container.querySelectorAll(".thumbnail-tile").forEach(tile => {
      tile.addEventListener("click", () => {
        container.querySelectorAll(".thumbnail-tile").forEach(t => t.classList.remove("active"));
        tile.classList.add("active");
        if (mainImg) mainImg.src = tile.getAttribute("data-src");
      });
    });

    container.querySelectorAll(".variant-choice-pill").forEach(pill => {
      pill.addEventListener("click", () => {
        const group = pill.parentElement;
        if (group) {
          group.querySelectorAll(".variant-choice-pill").forEach(btn => {
            btn.classList.remove("active");
            btn.style.borderColor = "#CBD5E1";
            btn.style.background = "#FFFFFF";
            btn.style.color = "#334155";
          });
        }
        pill.classList.add("active");
        pill.style.borderColor = "#2563EB";
        pill.style.background = "#EFF6FF";
        pill.style.color = "#1D4ED8";
      });
    });

    let quantity = 1;
    const maxQty = Math.max(1, product.availableStock || 1);
    const qtyVal = document.getElementById("details-qty-val");
    const decBtn = document.getElementById("btn-qty-dec");
    const incBtn = document.getElementById("btn-qty-inc");

    if (decBtn) {
      decBtn.addEventListener("click", () => {
        if (quantity > 1) {
          quantity--;
          if (qtyVal) qtyVal.textContent = quantity;
        }
      });
    }

    if (incBtn) {
      incBtn.addEventListener("click", () => {
        if (quantity < maxQty) {
          quantity++;
          if (qtyVal) qtyVal.textContent = quantity;
        }
      });
    }

    const addBtn = document.getElementById("btn-details-add");
    if (addBtn) {
      addBtn.addEventListener("click", async () => {
        if (!AuthService || !AuthService.isAuthenticated()) {
          window.location.href = `login.html?redirect=${encodeURIComponent(`product-details.html?id=${product.id}`)}`;
          return;
        }
        addBtn.disabled = true;
        try {
          await CartService.addItem(product.id, quantity);
          UIState.showToast(`Added ${quantity} item(s) to cart!`, "success", "bi-cart-check");
        } catch (err) {
          UIState.showToast(err.message || "Failed to add product to cart.", "error", "bi-exclamation-triangle");
        } finally {
          addBtn.disabled = false;
        }
      });
    }

    const buyBtn = document.getElementById("btn-details-buy");
    if (buyBtn) {
      buyBtn.addEventListener("click", async () => {
        if (!AuthService || !AuthService.isAuthenticated()) {
          window.location.href = `login.html?redirect=checkout.html`;
          return;
        }
        buyBtn.disabled = true;
        try {
          await CartService.addItem(product.id, quantity);
          window.location.href = "checkout.html";
        } catch (err) {
          buyBtn.disabled = false;
          UIState.showToast(err.message || "Cannot proceed to checkout", "error");
        }
      });
    }
  },

  async loadProductReviews(productId) {
    const listEl = document.getElementById("product-reviews-list");
    const formWrap = document.getElementById("product-review-form-wrap");
    if (!listEl) return;

    try {
      const pageData = await ProductService.getProductReviews(productId, 0, 10);
      const reviews = pageData.items || [];
      if (reviews.length === 0) {
        listEl.innerHTML = `<p style="color:#64748B; font-size:0.9rem;">No customer reviews yet.</p>`;
      } else {
        listEl.innerHTML = reviews.map(r => `
          <div style="padding:0.9rem 0; border-bottom:1px solid #F1F5F9;">
            <div style="display:flex; justify-content:space-between; align-items:center; gap:0.5rem; flex-wrap:wrap;">
              <strong>${UIState.escapeHTML(r.customerName)}</strong>
              <div>
                ${r.verifiedPurchase ? `<span style="font-size:0.75rem; color:#059669; font-weight:600; margin-right:0.5rem;"><i class="bi bi-patch-check-fill"></i> Verified Purchase</span>` : ""}
                <span>${UIState.renderStars(r.rating)}</span>
              </div>
            </div>
            <p style="margin:0.4rem 0 0; color:#475569; font-size:0.9rem;">${UIState.escapeHTML(r.comment || "")}</p>
          </div>
        `).join("");
      }
    } catch {
      listEl.innerHTML = `<p style="color:#EF4444; font-size:0.9rem;">Unable to load reviews.</p>`;
    }

    if (formWrap) {
      if (!AuthService || !AuthService.isAuthenticated()) {
        formWrap.innerHTML = `<a href="login.html?redirect=${encodeURIComponent(`product-details.html?id=${productId}`)}" class="btn-secondary" style="font-size:0.85rem;">Sign in to write a review</a>`;
      } else {
        formWrap.innerHTML = `
          <h4 style="font-size:1rem; margin-bottom:0.75rem;">Write a Review</h4>
          <form id="product-review-form" style="display:flex; flex-direction:column; gap:0.75rem; max-width:520px;">
            <select id="review-rating" class="auth-input" style="padding-left:0.85rem;">
              <option value="5">5 Stars - Excellent</option>
              <option value="4">4 Stars - Good</option>
              <option value="3">3 Stars - Average</option>
              <option value="2">2 Stars - Fair</option>
              <option value="1">1 Star - Poor</option>
            </select>
            <textarea id="review-comment" rows="3" placeholder="Share your experience with this product..." style="padding:0.65rem; border:1px solid #CBD5E1; border-radius:6px;"></textarea>
            <button type="submit" class="btn-primary" style="width:fit-content; padding:0.55rem 1.25rem;">Submit Review</button>
          </form>
        `;
        document.getElementById("product-review-form").addEventListener("submit", async (e) => {
          e.preventDefault();
          const rating = document.getElementById("review-rating").value;
          const comment = document.getElementById("review-comment").value;
          try {
            await ProductService.addProductReview(productId, rating, comment);
            if (window.RecommendationService) {
              RecommendationService.recordInteraction(productId, "REVIEW", "product_review").catch(() => {});
            }
            UIState.showToast("Review submitted!", "success");
            this.loadProductReviews(productId);
          } catch (err) {
            UIState.showToast(err.message || "Failed to submit review", "error");
          }
        });
      }
    }
  },

  async loadSimilarProducts(productId) {
    const grid = document.getElementById("similar-products-grid");
    if (!grid) return;

    UIState.renderLoadingSkeleton(grid, "product", 4);
    try {
      const similar = await RecommendationService.getSimilarProducts(productId, 4);
      if (!similar || similar.length === 0) {
        UIState.renderEmpty(grid, {
          title: "No Similar Items Found",
          message: "No similar products available in the catalog yet."
        });
        return;
      }
      grid.innerHTML = similar.map(p => this.renderProductCard(p)).join("");
    } catch (err) {
      UIState.renderError(grid, {
        title: "Similar Recommendations Unavailable",
        error: err,
        retryCallback: () => this.loadSimilarProducts(productId)
      });
    }
  },

  async loadFrequentlyBoughtTogether(productId) {
    const grid = document.getElementById("fbt-products-grid");
    if (!grid) return;

    UIState.renderLoadingSkeleton(grid, "product", 4);
    try {
      const items = await RecommendationService.getFrequentlyBoughtTogether(productId, 4);
      if (!items || items.length === 0) {
        UIState.renderEmpty(grid, {
          title: "No Co-Purchase Data Yet",
          message: "Frequently bought together pairs appear as customers complete multi-item orders."
        });
        return;
      }
      grid.innerHTML = items.map(p => this.renderProductCard(p)).join("");
    } catch (err) {
      UIState.renderError(grid, {
        title: "Recommendations Unavailable",
        error: err,
        retryCallback: () => this.loadFrequentlyBoughtTogether(productId)
      });
    }
  }
};

window.ProductsPage = ProductsPage;
