/**
 * SMARTBUY AI - Product Comparison Controller
 * Fetches real product specs from /api/products/{id} and renders side-by-side matrix.
 */

const ComparePage = {
  selectedProductIds: [],
  productsData: [],

  init() {
    this.readUrlParams();
    this.initSearchPicker();
    this.initHighlightDifferences();
    this.loadComparisonData();
  },

  readUrlParams() {
    const params = new URLSearchParams(window.location.search);
    const ids = params.get("ids");
    if (ids) {
      this.selectedProductIds = ids.split(",").map(id => id.trim()).filter(Boolean).slice(0, 4);
    }
  },

  updateUrl() {
    const url = new URL(window.location);
    if (this.selectedProductIds.length > 0) url.searchParams.set("ids", this.selectedProductIds.join(","));
    else url.searchParams.delete("ids");
    window.history.replaceState({}, "", url);
  },

  initSearchPicker() {
    const searchInput = document.getElementById("compare-search-input");
    const dropdown = document.getElementById("compare-search-results");
    if (!searchInput || !dropdown) return;

    let debounceTimer = null;
    searchInput.addEventListener("input", (e) => {
      const q = e.target.value.trim();
      clearTimeout(debounceTimer);

      if (q.length < 2) {
        dropdown.classList.remove("active");
        dropdown.innerHTML = "";
        return;
      }

      dropdown.innerHTML = `<div style="padding: 1rem; color: #94A3B8; text-align: center; font-size: 0.85rem;">Searching backend catalogue...</div>`;
      dropdown.classList.add("active");

      debounceTimer = setTimeout(async () => {
        try {
          const results = await ProductService.searchProducts(q, 5);
          if (!results || results.length === 0) {
            dropdown.innerHTML = `<div style="padding: 1rem; color: #94A3B8; text-align: center; font-size: 0.85rem;">No products found matching "${UIState.escapeHTML(q)}".</div>`;
            return;
          }

          dropdown.innerHTML = results.map(p => {
            const safeName = UIState.escapeHTML(p.name);
            const safeImg = UIState.safeUrl(p.image);
            return `
              <div class="search-result-item" data-id="${UIState.escapeHTML(p.id)}">
                ${safeImg ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" class="search-result-thumb" loading="lazy" decoding="async">` : ""}
                <div class="search-result-info">
                  <div class="search-result-name">${safeName}</div>
                  <div class="search-result-meta">${UIState.escapeHTML(p.categoryName || "Product")} • ${UIState.formatINR(p.price)}</div>
                </div>
                <button class="btn-primary" type="button" style="padding: 0.3rem 0.75rem; font-size: 0.75rem;">+ Add</button>
              </div>
            `;
          }).join("");

          dropdown.querySelectorAll(".search-result-item").forEach(item => {
            item.addEventListener("click", () => {
              const id = item.getAttribute("data-id");
              this.addProduct(id);
              dropdown.classList.remove("active");
              searchInput.value = "";
            });
          });
        } catch (err) {
          dropdown.innerHTML = `<div style="padding: 1rem; color: #EF4444; font-size: 0.85rem;">Search failed: ${UIState.escapeHTML(err.message)}</div>`;
        }
      }, 300);
    });

    document.addEventListener("click", (e) => {
      if (!e.target.closest("#compare-search-wrapper")) dropdown.classList.remove("active");
    });
  },

  initHighlightDifferences() {
    const toggle = document.getElementById("toggle-highlight-diff");
    if (toggle) {
      toggle.addEventListener("change", (e) => {
        const table = document.getElementById("compare-matrix-table");
        if (table) table.classList.toggle("highlight-diff", e.target.checked);
      });
    }
  },

  async addProduct(id) {
    if (this.selectedProductIds.includes(String(id))) {
      UIState.showToast("Product is already in the comparison matrix.", "info");
      return;
    }
    if (this.selectedProductIds.length >= 4) {
      UIState.showToast("You can compare up to 4 products simultaneously.", "warning");
      return;
    }
    this.selectedProductIds.push(String(id));
    this.updateUrl();
    await this.loadComparisonData();
  },

  removeProduct(id) {
    this.selectedProductIds = this.selectedProductIds.filter(item => String(item) !== String(id));
    this.updateUrl();
    this.loadComparisonData();
  },

  async loadComparisonData() {
    const container = document.getElementById("compare-matrix-container");
    if (!container) return;

    if (this.selectedProductIds.length === 0) {
      UIState.renderEmpty(container, {
        title: "Comparison Matrix Empty",
        message: "Search and add up to 4 products above to compare specifications side-by-side.",
        icon: "bi-arrow-left-right"
      });
      return;
    }

    container.innerHTML = `<div style="padding: 5rem 0; text-align: center;"><i class="bi bi-arrow-clockwise spin-icon" style="font-size: 2.5rem; color: #4569E8;"></i></div>`;

    try {
      this.productsData = await Promise.all(this.selectedProductIds.map(id => ProductService.getProductById(id)));
      this.renderMatrix(container);
    } catch (err) {
      UIState.renderError(container, {
        title: "Unable to Load Comparison",
        error: err,
        retryCallback: () => this.loadComparisonData()
      });
    }
  },

  renderMatrix(container) {
    const products = this.productsData;
    const allSpecKeys = new Set();
    products.forEach(p => {
      if (p.specs && typeof p.specs === "object") {
        Object.keys(p.specs).forEach(k => allSpecKeys.add(k));
      }
    });
    const specKeysArray = Array.from(allSpecKeys);

    container.innerHTML = `
      <div style="overflow-x: auto; background: #FFFFFF; border-radius: var(--radius-lg); border: 1px solid #E2E8F0; box-shadow: var(--shadow-sm);">
        <table id="compare-matrix-table" class="compare-table" style="width: 100%; border-collapse: collapse; min-width: 650px;">
          <thead>
            <tr>
              <th style="padding: 1.5rem; width: 220px; text-align: left; background: #F8FAFC; border-bottom: 2px solid #E2E8F0;">Product (${products.length}/4)</th>
              ${products.map(p => {
                const safeName = UIState.escapeHTML(p.name);
                const safeImg = UIState.safeUrl(p.image);
                return `
                  <th style="padding: 1.5rem; text-align: center; border-bottom: 2px solid #E2E8F0; vertical-align: top;">
                    <button class="btn-remove-compare" type="button" data-id="${UIState.escapeHTML(p.id)}" style="float: right; color: #94A3B8; font-size: 1.1rem; cursor: pointer;" title="Remove"><i class="bi bi-x-circle-fill"></i></button>
                    ${safeImg ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" loading="lazy" decoding="async" style="height: 120px; object-fit: contain; margin: 0 auto 0.75rem; display: block;">` : ""}
                    <h4 style="font-size: 0.95rem; font-weight: 700; color: #101B36; margin-bottom: 0.4rem;">
                      <a href="product-details.html?id=${encodeURIComponent(p.id)}">${safeName}</a>
                    </h4>
                    <div style="font-size: 1.1rem; font-weight: 800; color: #4569E8; font-family: 'Outfit'; margin-bottom: 0.6rem;">${UIState.formatINR(p.price)}</div>
                    <button class="btn-add-to-cart" type="button" data-product-id="${UIState.escapeHTML(p.id)}" style="width: 100%; font-size: 0.82rem; padding: 0.45rem;">
                      <i class="bi bi-cart-plus"></i> Add
                    </button>
                  </th>
                `;
              }).join("")}
            </tr>
          </thead>
          <tbody>
            <tr>
              <td class="compare-row-label">Category</td>
              ${products.map(p => `<td class="compare-row-val">${UIState.escapeHTML(p.categoryName || "—")}</td>`).join("")}
            </tr>
            <tr>
              <td class="compare-row-label">Brand</td>
              ${products.map(p => `<td class="compare-row-val">${UIState.escapeHTML(p.brandName || "—")}</td>`).join("")}
            </tr>
            <tr>
              <td class="compare-row-label">Rating</td>
              ${products.map(p => `<td class="compare-row-val">${UIState.renderStars(p.rating || 0)} (${Number(p.reviewsCount || 0)})</td>`).join("")}
            </tr>
            <tr>
              <td class="compare-row-label">Stock Status</td>
              ${products.map(p => `<td class="compare-row-val"><span style="color: ${p.inStock ? "#059669" : "#DC2626"}; font-weight: 600;">${p.inStock ? `In Stock (${p.availableStock})` : "Out of Stock"}</span></td>`).join("")}
            </tr>
            ${specKeysArray.map(key => {
              const values = products.map(p => (p.specs && p.specs[key]) ? String(p.specs[key]) : "—");
              const isDifferent = new Set(values).size > 1;
              return `
                <tr class="${isDifferent ? "row-diff" : ""}">
                  <td class="compare-row-label">${UIState.escapeHTML(key)}</td>
                  ${values.map(val => `<td class="compare-row-val">${UIState.escapeHTML(val)}</td>`).join("")}
                </tr>
              `;
            }).join("")}
          </tbody>
        </table>
      </div>
    `;

    container.querySelectorAll(".btn-remove-compare").forEach(btn => {
      btn.addEventListener("click", () => this.removeProduct(btn.getAttribute("data-id")));
    });
  }
};

window.ComparePage = ComparePage;
