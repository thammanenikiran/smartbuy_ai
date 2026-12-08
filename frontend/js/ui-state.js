/**
 * SMARTBUY AI - Production UI State Renderer & Security Helpers
 * Handles Loading, Data, Empty, API Error, Network Offline, and Unauthorized states.
 * Includes strict XSS escaping and safe URL validation.
 */

const UIState = {
  escapeHTML(value) {
    return String(value ?? "").replace(/[&<>"']/g, ch => ({
      "&": "&amp;",
      "<": "&lt;",
      ">": "&gt;",
      '"': "&quot;",
      "'": "&#39;"
    })[ch]);
  },

  safeUrl(url, fallback = "") {
    if (!url || typeof url !== "string") return fallback;
    const trimmed = url.trim();
    if (!trimmed) return fallback;
    if (/^\/uploads\//i.test(trimmed) && window.API_CONFIG && API_CONFIG.BASE_URL && API_CONFIG.BASE_URL !== window.location.origin) {
      return `${API_CONFIG.BASE_URL.replace(/\/+$/, "")}${trimmed}`;
    }
    if (/^(https?:\/\/|\/|\.\.?\/|assets\/)/i.test(trimmed)) {
      return trimmed;
    }
    return fallback;
  },

  formatINR(amount) {
    if (amount === undefined || amount === null || isNaN(Number(amount))) return "₹0";
    return new Intl.NumberFormat("en-IN", {
      style: "currency",
      currency: "INR",
      maximumFractionDigits: 2
    }).format(Number(amount));
  },

  renderStars(rating = 0) {
    const val = Math.max(0, Math.min(5, Number(rating) || 0));
    const full = Math.floor(val);
    const half = val % 1 >= 0.5;
    let html = "";
    for (let i = 0; i < full; i++) html += '<i class="bi bi-star-fill text-amber-400"></i>';
    if (half) html += '<i class="bi bi-star-half text-amber-400"></i>';
    const empty = 5 - full - (half ? 1 : 0);
    for (let i = 0; i < empty; i++) html += '<i class="bi bi-star text-slate-300"></i>';
    return html;
  },

  renderLoadingSkeleton(container, type = "product", count = 4) {
    if (!container) return;

    if (type === "category") {
      container.innerHTML = Array.from({ length: count }).map(() => `
        <div class="category-card skeleton-shimmer" style="height: 120px; opacity: 0.7;"></div>
      `).join("");
      return;
    }

    if (type === "ai") {
      container.innerHTML = Array.from({ length: count }).map(() => `
        <div class="skeleton-ai-card">
          <div class="skeleton-media skeleton-shimmer-dark" style="height: 220px;"></div>
          <div class="skeleton-body" style="padding: 1.5rem;">
            <div class="skeleton-badge skeleton-shimmer-dark" style="width: 120px; height: 18px; margin-bottom: 0.5rem;"></div>
            <div class="skeleton-title skeleton-shimmer-dark"></div>
            <div class="skeleton-title-sm skeleton-shimmer-dark"></div>
            <div class="skeleton-price-box skeleton-shimmer-dark"></div>
            <div class="skeleton-btn skeleton-shimmer-dark" style="margin-top: 1rem;"></div>
          </div>
        </div>
      `).join("");
      return;
    }

    container.innerHTML = Array.from({ length: count }).map(() => `
      <div class="skeleton-card">
        <div class="skeleton-media skeleton-shimmer"></div>
        <div class="skeleton-body">
          <div class="skeleton-badge skeleton-shimmer"></div>
          <div class="skeleton-title skeleton-shimmer"></div>
          <div class="skeleton-title-sm skeleton-shimmer"></div>
          <div class="skeleton-price-box skeleton-shimmer"></div>
          <div class="skeleton-actions">
            <div class="skeleton-btn skeleton-shimmer"></div>
            <div class="skeleton-btn skeleton-shimmer" style="width: 40px;"></div>
          </div>
        </div>
      </div>
    `).join("");
  },

  renderEmpty(container, {
    title = "No Products Available",
    message = "There are currently no items matching your criteria in the catalog.",
    icon = "bi-box-seam",
    actionText = null,
    actionCallback = null,
    isDark = false
  } = {}) {
    if (!container) return;

    container.innerHTML = `
      <div class="ui-state-container">
        <div class="ui-state-card ${isDark ? "ui-state-card-dark" : ""}">
          <div class="ui-state-icon empty">
            <i class="bi ${this.escapeHTML(icon)}"></i>
          </div>
          <h3 class="ui-state-title">${this.escapeHTML(title)}</h3>
          <p class="ui-state-desc">${this.escapeHTML(message)}</p>
          ${actionText ? `
            <button class="btn-state-action" id="state-action-btn" type="button">
              <span>${this.escapeHTML(actionText)}</span>
              <i class="bi bi-arrow-right"></i>
            </button>
          ` : ""}
        </div>
      </div>
    `;

    if (actionText && actionCallback) {
      const btn = container.querySelector("#state-action-btn");
      if (btn) btn.addEventListener("click", actionCallback);
    }
  },

  renderError(container, {
    title = null,
    message = null,
    error = null,
    retryCallback = null,
    isDark = false
  } = {}) {
    if (!container) return;

    const isBackendUnconfigured = window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED;
    const isNetwork = error ? Boolean(error.isNetworkError || error.isServiceUnavailable) : isBackendUnconfigured;
    const finalTitle = title || (isNetwork ? "Backend Service Unavailable" : "Unable to Load Data");
    const finalMessage = message || (isBackendUnconfigured
      ? API_CONFIG.UNAVAILABLE_MESSAGE
      : (isNetwork
        ? `Cannot connect to the backend server at ${API_CONFIG.BASE_URL}. Please ensure your Java Spring Boot service is running.`
        : (error ? error.message : "An unexpected API error occurred while retrieving information.")));
    const iconClass = isNetwork ? "bi-wifi-off" : "bi-exclamation-triangle-fill";
    const stateType = isNetwork ? "offline" : "error";
    const statusLabel = isBackendUnconfigured
      ? "Static GitHub Pages Frontend (Backend Not Configured)"
      : (error && error.status ? `HTTP ${this.escapeHTML(error.status)}` : (isNetwork ? "Connection Refused / Offline" : "Client Error"));
    const targetLabel = API_CONFIG.BASE_URL || "Not configured";

    container.innerHTML = `
      <div class="ui-state-container">
        <div class="ui-state-card ${isDark ? "ui-state-card-dark" : ""}">
          <div class="ui-state-icon ${stateType}">
            <i class="bi ${iconClass}"></i>
          </div>
          <h3 class="ui-state-title">${this.escapeHTML(finalTitle)}</h3>
          <p class="ui-state-desc">${this.escapeHTML(finalMessage)}</p>
          <div class="ui-state-meta-box">
            Status: ${statusLabel} • Target: ${this.escapeHTML(targetLabel)}
          </div>
          ${retryCallback ? `
            <button class="btn-retry" id="btn-state-retry" type="button">
              <i class="bi bi-arrow-clockwise spin-icon"></i>
              <span>Retry Connection</span>
            </button>
          ` : ""}
        </div>
      </div>
    `;

    if (retryCallback) {
      const btn = container.querySelector("#btn-state-retry");
      if (btn) {
        btn.addEventListener("click", () => {
          btn.innerHTML = '<i class="bi bi-arrow-clockwise spin-icon"></i> Connecting...';
          btn.disabled = true;
          retryCallback();
        });
      }
    }
  },

  renderUnauthorized(container, {
    title = "Sign In Required",
    message = "Please sign in to continue.",
    loginUrl = "login.html",
    isDark = false
  } = {}) {
    if (!container) return;

    container.innerHTML = `
      <div class="ui-state-container">
        <div class="ui-state-card ${isDark ? "ui-state-card-dark" : ""}">
          <div class="ui-state-icon unauth">
            <i class="bi bi-person-lock"></i>
          </div>
          <h3 class="ui-state-title">${this.escapeHTML(title)}</h3>
          <p class="ui-state-desc">${this.escapeHTML(message)}</p>
          <a href="${this.escapeHTML(this.safeUrl(loginUrl, "login.html"))}" class="btn-state-action">
            <i class="bi bi-box-arrow-in-right"></i>
            <span>Sign In to Continue</span>
          </a>
        </div>
      </div>
    `;
  },

  showToast(message, type = "success", icon = "bi-check-circle-fill") {
    let container = document.querySelector(".toast-container");
    if (!container) {
      container = document.createElement("div");
      container.className = "toast-container";
      document.body.appendChild(container);
    }

    const toast = document.createElement("div");
    toast.className = "smart-toast";

    const iconWrap = document.createElement("div");
    iconWrap.className = `toast-icon ${type}`;
    const iconEl = document.createElement("i");
    iconEl.className = `bi ${icon}`;
    iconWrap.appendChild(iconEl);

    const msgEl = document.createElement("div");
    msgEl.style.fontSize = "0.9rem";
    msgEl.textContent = String(message || "");

    toast.appendChild(iconWrap);
    toast.appendChild(msgEl);
    container.appendChild(toast);

    setTimeout(() => {
      toast.classList.add("hide");
      setTimeout(() => toast.remove(), 300);
    }, 4000);
  }
};

window.UIState = UIState;
