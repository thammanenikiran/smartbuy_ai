/**
 * SMARTBUY AI - Main Orchestration Engine
 * Coordinates Session Verification, Navigation Auth State, Cart Drawer,
 * Wishlist Synchronization, Quick View Modal, and Global Event Handlers.
 */

document.addEventListener("DOMContentLoaded", async () => {
  // 1. Verify existing JWT session with Spring Security backend
  if (window.AuthService) {
    await AuthService.checkSession();
  }

  // 2. Fetch authenticated cart & wishlist from backend
  if (window.CartService) {
    try {
      await CartService.fetchCart();
    } catch (e) {
      console.warn("Cart initialization deferred:", e.message);
    }
  }
  if (window.CustomerService && window.AuthService && AuthService.isAuthenticated()) {
    try {
      await CustomerService.fetchWishlist();
    } catch (e) {
      console.warn("Wishlist initialization deferred:", e.message);
    }
  }

  // 3. Initialize Shared UI Components
  initStaticHostingNotice();
  initNavbar();
  syncGlobalAuthHeader();
  initNotificationDropdown();
  initWishlistGlobal();
  initCartDrawer();
  initQuickViewModal();
  initGlobalSearch();
  initGlobalSecurityEvents();

  // 4. Initialize Page-Specific Controller if present
  if (window.HomePage && (document.getElementById("categories-section") || document.querySelector(".hero-section"))) {
    HomePage.init();
  }

  window.dispatchEvent(new CustomEvent("smartbuy:app-ready"));
});

function initStaticHostingNotice() {
  if (!window.API_CONFIG || API_CONFIG.IS_BACKEND_CONFIGURED) return;
  if (document.getElementById("smartbuy-static-notice")) return;

  const banner = document.createElement("div");
  banner.id = "smartbuy-static-notice";
  banner.setAttribute("role", "status");
  banner.style.cssText =
    "background:#FFFBEB;border-bottom:1px solid #FDE68A;color:#92400E;padding:0.65rem 1rem;font-size:0.875rem;display:flex;align-items:center;justify-content:center;gap:0.6rem;flex-wrap:wrap;text-align:center;z-index:950;position:relative;";
  banner.innerHTML = `
    <i class="bi bi-cloud-slash" aria-hidden="true"></i>
    <span><strong>Static Preview Mode:</strong> ${UIState.escapeHTML(API_CONFIG.UNAVAILABLE_MESSAGE)}</span>
  `;

  const header = document.querySelector("header.smart-navbar");
  if (header && header.parentNode) {
    header.parentNode.insertBefore(banner, header.nextSibling);
  } else if (document.body) {
    document.body.insertBefore(banner, document.body.firstChild);
  }
}

function initGlobalSecurityEvents() {
  window.addEventListener("smartbuy:auth-changed", () => {
    syncGlobalAuthHeader();
  });

  window.addEventListener("smartbuy:session-expired", () => {
    if (window.UIState) {
      UIState.showToast("Your session expired. Please sign in again.", "warning", "bi-person-lock");
    }
  });

  window.addEventListener("smartbuy:forbidden", (e) => {
    if (window.UIState) {
      const msg = (e.detail && e.detail.message) || "Access denied for your account role.";
      UIState.showToast(msg, "error", "bi-shield-exclamation");
    }
  });
}

function syncGlobalAuthHeader() {
  const authContainer = document.getElementById("nav-auth-container");
  if (!authContainer || !window.AuthService) return;

  const user = AuthService.getCurrentUser();
  const isAuth = AuthService.isAuthenticated() && user;

  if (isAuth) {
    const firstName = UIState.escapeHTML(user.fullName ? user.fullName.split(" ")[0] : "Account");
    const isAdmin = AuthService.isAdmin();
    authContainer.innerHTML = `
      <div style="display: flex; align-items: center; gap: 0.5rem;">
        ${isAdmin ? `<a href="admin/dashboard.html" class="btn-secondary" style="padding: 0.45rem 0.85rem; font-size: 0.82rem; white-space: nowrap;"><i class="bi bi-shield-check"></i> Admin</a>` : ""}
        <a href="profile.html" class="btn-primary nav-sign-in" style="text-decoration: none; padding: 0.5rem 1rem; font-size: 0.88rem; white-space: nowrap;">
          <i class="bi bi-person-check"></i>
          <span>${firstName}</span>
        </a>
      </div>
    `;
  } else {
    authContainer.innerHTML = `
      <a href="login.html" class="btn-primary nav-sign-in" style="text-decoration: none; padding: 0.5rem 1rem; font-size: 0.88rem; white-space: nowrap;">
        <i class="bi bi-person"></i>
        <span>Sign In</span>
      </a>
    `;
  }

  const mobileAuthLink = document.getElementById("mobile-auth-link");
  if (mobileAuthLink) {
    mobileAuthLink.href = isAuth ? "profile.html" : "login.html";
    mobileAuthLink.textContent = isAuth ? "Customer Profile" : "Sign In";
  }
}

/* ==========================================================================
   1. NAVBAR & RESPONSIVE DRAWER
   ========================================================================== */
function initNavbar() {
  const navbar = document.querySelector(".smart-navbar");
  const mobileToggle = document.querySelector(".mobile-toggle-btn");
  const mobileDrawer = document.querySelector(".mobile-nav-drawer");
  const closeMobileBtn = document.querySelector(".btn-close-mobile-drawer");
  const overlay = document.querySelector(".cart-drawer-overlay");

  if (navbar) {
    window.addEventListener("scroll", () => {
      if (window.scrollY > 40) navbar.classList.add("scrolled");
      else navbar.classList.remove("scrolled");
    });
  }

  if (mobileToggle && mobileDrawer) {
    mobileToggle.addEventListener("click", () => {
      mobileDrawer.classList.add("active");
      if (overlay) overlay.classList.add("active");
      mobileToggle.setAttribute("aria-expanded", "true");
    });
  }

  if (closeMobileBtn && mobileDrawer) {
    closeMobileBtn.addEventListener("click", () => {
      mobileDrawer.classList.remove("active");
      if (overlay && !document.querySelector(".cart-drawer.active")) {
        overlay.classList.remove("active");
      }
      if (mobileToggle) mobileToggle.setAttribute("aria-expanded", "false");
    });
  }
}

/* ==========================================================================
   2. GLOBAL LIVE SEARCH BAR (ON NON-HOME PAGES)
   ========================================================================== */
function initGlobalSearch() {
  if (window.HomePage && (document.getElementById("categories-section") || document.querySelector(".hero-section"))) {
    return; // HomePage manages its own search dropdown
  }

  const searchInput = document.querySelector(".nav-search-input");
  const dropdown = document.querySelector(".search-results-dropdown");
  if (!searchInput || !dropdown || !window.ProductService) return;

  let debounceTimer = null;
  searchInput.addEventListener("input", () => {
    const query = searchInput.value.trim();
    clearTimeout(debounceTimer);

    if (query.length < 2) {
      dropdown.classList.remove("active");
      dropdown.innerHTML = "";
      return;
    }

    dropdown.innerHTML = '<div class="home-search-message" style="padding: 0.75rem; color: #64748B;">Searching...</div>';
    dropdown.classList.add("active");

    debounceTimer = setTimeout(async () => {
      try {
        const products = await ProductService.searchProducts(query, 5);
        if (!products || products.length === 0) {
          dropdown.innerHTML = '<div class="home-search-message" style="padding: 0.75rem; color: #64748B;">No products found.</div>';
          return;
        }
        dropdown.innerHTML = products.map(p => {
          const name = UIState.escapeHTML(p.name);
          const img = UIState.safeUrl(p.image);
          return `
            <a class="search-result-item" href="product-details.html?id=${encodeURIComponent(p.id)}">
              ${img ? `<img src="${UIState.escapeHTML(img)}" alt="${name}" class="search-result-thumb" loading="lazy">` : ""}
              <span class="search-result-info">
                <span class="search-result-name">${name}</span>
                <span class="search-result-price">${UIState.formatINR(p.price)}</span>
              </span>
              <i class="bi bi-chevron-right"></i>
            </a>
          `;
        }).join("");
      } catch {
        dropdown.innerHTML = '<div class="home-search-message" style="padding: 0.75rem; color: #EF4444;">Search unavailable.</div>';
      }
    }, 300);
  });

  searchInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && searchInput.value.trim()) {
      const q = searchInput.value.trim();
      if (window.CustomerService && AuthService.isAuthenticated()) {
        CustomerService.recordSearch(q).catch(() => {});
      }
      window.location.href = `products.html?search=${encodeURIComponent(q)}`;
    }
  });

  document.addEventListener("click", (e) => {
    if (!e.target.closest(".nav-search-wrapper")) dropdown.classList.remove("active");
  });
}

/* ==========================================================================
   3. CUSTOMER NOTIFICATIONS DROPDOWN (ORDER & COMPLAINT UPDATES)
   ========================================================================== */
function initNotificationDropdown() {
  const trigger = document.getElementById("btn-notifications-trigger");
  const dropdown = document.getElementById("notification-dropdown");
  if (!trigger || !dropdown) return;

  function renderEmpty() {
    const listEl = dropdown.querySelector(".notification-list");
    const countPill = trigger.querySelector(".notification-count-pill");
    if (listEl) {
      listEl.innerHTML = `
        <div class="notification-empty">
          <i class="bi bi-bell-slash" style="font-size: 1.5rem; display: block; margin-bottom: 0.5rem; color: #94A3B8;"></i>
          No unread notifications at this time.
        </div>
      `;
    }
    if (countPill) countPill.style.display = "none";
  }

  trigger.addEventListener("click", (e) => {
    e.stopPropagation();
    dropdown.classList.toggle("active");
  });

  document.addEventListener("click", (e) => {
    if (!dropdown.contains(e.target) && e.target !== trigger) {
      dropdown.classList.remove("active");
    }
  });

  renderEmpty();
}

/* ==========================================================================
   4. GLOBAL WISHLIST SYNCHRONIZATION
   ========================================================================== */
function initWishlistGlobal() {
  function updateWishlistBadges() {
    if (!window.CustomerService) return;
    const count = CustomerService.getWishlist().length;
    document.querySelectorAll(".wishlist-count-pill").forEach(pill => {
      pill.textContent = count;
      pill.style.display = count > 0 ? "flex" : "none";
    });
    document.querySelectorAll(".btn-wishlist-toggle").forEach(btn => {
      const pid = btn.getAttribute("data-product-id");
      if (pid && CustomerService.isInWishlist(pid)) {
        btn.classList.add("active");
        btn.innerHTML = '<i class="bi bi-heart-fill" style="color: #EF4444;"></i>';
      } else if (pid) {
        btn.classList.remove("active");
        btn.innerHTML = '<i class="bi bi-heart"></i>';
      }
    });
  }

  document.addEventListener("click", async (e) => {
    const btn = e.target.closest(".btn-wishlist-toggle");
    if (!btn || !window.CustomerService) return;
    e.preventDefault();
    e.stopPropagation();

    const productId = btn.getAttribute("data-product-id");
    if (!productId) return;

    btn.disabled = true;
    try {
      const isAdded = await CustomerService.toggleWishlist({ id: productId });
      UIState.showToast(
        isAdded ? "Saved to your wishlist!" : "Removed from your wishlist.",
        isAdded ? "success" : "info",
        isAdded ? "bi-heart-fill" : "bi-heart"
      );
      updateWishlistBadges();
    } catch (err) {
      if (err && err.isUnauthorized) {
        UIState.showToast("Please sign in to save items to your wishlist.", "warning", "bi-person-lock");
        setTimeout(() => { window.location.href = `login.html?redirect=${encodeURIComponent(window.location.pathname.split("/").pop() || "index.html")}`; }, 1000);
      } else {
        UIState.showToast(err.message || "Wishlist update failed.", "error", "bi-exclamation-triangle");
      }
    } finally {
      btn.disabled = false;
    }
  });

  window.addEventListener("smartbuy:wishlist-updated", updateWishlistBadges);
  updateWishlistBadges();
}

/* ==========================================================================
   5. PRODUCTION CART DRAWER & EVENTS
   ========================================================================== */
function initCartDrawer() {
  const cartDrawer = document.querySelector(".cart-drawer");
  const overlay = document.querySelector(".cart-drawer-overlay");
  const cartTriggers = document.querySelectorAll(".btn-cart-trigger");
  const closeDrawerBtn = document.querySelector(".btn-close-drawer");

  function openDrawer() {
    if (cartDrawer) cartDrawer.classList.add("active");
    if (overlay) overlay.classList.add("active");
    renderCartDrawerItems();
  }

  function closeDrawer() {
    if (cartDrawer) cartDrawer.classList.remove("active");
    if (overlay && !document.querySelector(".mobile-nav-drawer.active")) {
      overlay.classList.remove("active");
    }
  }

  cartTriggers.forEach(btn => btn.addEventListener("click", openDrawer));
  if (closeDrawerBtn) closeDrawerBtn.addEventListener("click", closeDrawer);
  if (overlay) overlay.addEventListener("click", closeDrawer);

  document.addEventListener("click", async (e) => {
    const btn = e.target.closest(".btn-add-to-cart, .btn-ai-add-cart, .btn-modal-add-cart");
    if (!btn) return;

    const productId = btn.getAttribute("data-product-id");
    if (!productId) return;

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      UIState.showToast("Please sign in to add items to your cart.", "warning", "bi-person-lock");
      setTimeout(() => { window.location.href = `login.html?redirect=${encodeURIComponent(window.location.pathname.split("/").pop() || "products.html")}`; }, 900);
      return;
    }

    btn.disabled = true;
    const originalText = btn.innerHTML;
    btn.innerHTML = '<i class="bi bi-arrow-clockwise spin-icon"></i> Adding...';

    try {
      await CartService.addItem(productId, 1);
      UIState.showToast("Product added to your cart!", "success", "bi-cart-check");
      openDrawer();
    } catch (err) {
      if (err && err.isUnauthorized) {
        UIState.showToast("Please sign in to manage your shopping cart.", "warning", "bi-person-lock");
        setTimeout(() => { window.location.href = "login.html"; }, 1200);
      } else if (err && err.isNetworkError) {
        UIState.showToast("Cannot connect to backend service.", "error", "bi-wifi-off");
      } else {
        UIState.showToast(err.message || "Failed to add product to cart.", "error", "bi-exclamation-triangle");
      }
    } finally {
      btn.disabled = false;
      btn.innerHTML = originalText;
    }
  });

  window.addEventListener("smartbuy:cart-updated", (e) => {
    updateCartBadges(e.detail);
    renderCartDrawerItems(e.detail);
  });

  updateCartBadges(CartService.getCartData());
}

function updateCartBadges(cart) {
  const count = cart ? Number(cart.itemCount ?? cart.totalItems ?? (cart.items ? cart.items.length : 0)) : 0;
  document.querySelectorAll(".cart-count-pill").forEach(pill => {
    pill.textContent = count;
    pill.style.display = count > 0 ? "flex" : "none";
  });
}

function renderCartDrawerItems(cartData) {
  const body = document.querySelector(".cart-drawer-body");
  const subtotalEl = document.querySelector(".cart-subtotal-val");
  const totalEl = document.querySelector(".cart-total-val");
  const deliveryEl = document.querySelector(".cart-delivery-val");

  if (!body) return;

  const cart = cartData || CartService.getCartData();

  if (!cart || !cart.items || cart.items.length === 0) {
    body.innerHTML = `
      <div class="cart-empty-state">
        <i class="bi bi-cart-x"></i>
        <h3>Your shopping cart is empty</h3>
        <p>${AuthService && AuthService.isAuthenticated() ? "Add products from our catalog to begin checkout." : "Sign in and add products to your shopping cart."}</p>
      </div>
    `;
    if (subtotalEl) subtotalEl.textContent = "₹0";
    if (totalEl) totalEl.textContent = "₹0";
    if (deliveryEl) deliveryEl.textContent = "Calculated at checkout";
    return;
  }

  body.innerHTML = cart.items.map(item => {
    const safeName = UIState.escapeHTML(item.productName || "Product");
    const safeImg = UIState.safeUrl(item.primaryImageUrl || item.productImage);
    return `
      <div class="cart-item-row" data-item-id="${UIState.escapeHTML(item.id)}">
        ${safeImg
          ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" class="cart-item-thumb">`
          : `<div class="cart-item-thumb" style="display:flex;align-items:center;justify-content:center;background:#F1F5F9;color:#94A3B8;"><i class="bi bi-box"></i></div>`}
        <div class="cart-item-info">
          <h4>${safeName}</h4>
          <div class="cart-item-price">${UIState.formatINR(item.effectivePrice ?? item.unitPrice)}</div>
          <div class="cart-qty-control">
            <button class="qty-btn btn-qty-dec" type="button" data-id="${UIState.escapeHTML(item.id)}"><i class="bi bi-dash"></i></button>
            <span class="qty-value">${Number(item.quantity)}</span>
            <button class="qty-btn btn-qty-inc" type="button" data-id="${UIState.escapeHTML(item.id)}"><i class="bi bi-plus"></i></button>
          </div>
        </div>
        <button class="btn-remove-cart" type="button" data-id="${UIState.escapeHTML(item.id)}" title="Remove item">
          <i class="bi bi-trash"></i>
        </button>
      </div>
    `;
  }).join("");

  if (subtotalEl) subtotalEl.textContent = UIState.formatINR(cart.subtotal);
  if (deliveryEl) deliveryEl.textContent = Number(cart.deliveryCharge) === 0 ? "FREE" : UIState.formatINR(cart.deliveryCharge);
  if (totalEl) totalEl.textContent = UIState.formatINR(cart.finalPayableAmount ?? cart.totalAmount);

  body.querySelectorAll(".btn-qty-inc").forEach(btn => {
    btn.addEventListener("click", async () => {
      const id = btn.getAttribute("data-id");
      const current = cart.items.find(i => String(i.id) === String(id));
      if (current) {
        try {
          await CartService.updateQuantity(id, current.quantity + 1);
        } catch (err) {
          UIState.showToast(err.message || "Could not update quantity", "error");
        }
      }
    });
  });

  body.querySelectorAll(".btn-qty-dec").forEach(btn => {
    btn.addEventListener("click", async () => {
      const id = btn.getAttribute("data-id");
      const current = cart.items.find(i => String(i.id) === String(id));
      if (current) {
        try {
          await CartService.updateQuantity(id, current.quantity - 1);
        } catch (err) {
          UIState.showToast(err.message || "Could not update quantity", "error");
        }
      }
    });
  });

  body.querySelectorAll(".btn-remove-cart").forEach(btn => {
    btn.addEventListener("click", async () => {
      const id = btn.getAttribute("data-id");
      try {
        await CartService.removeItem(id);
      } catch (err) {
        UIState.showToast(err.message || "Could not remove item", "error");
      }
    });
  });
}

/* ==========================================================================
   6. QUICK VIEW PRODUCT MODAL (LIVE BACKEND DATA)
   ========================================================================== */
function initQuickViewModal() {
  const modalOverlay = document.querySelector(".modal-overlay");
  const closeBtn = document.querySelector(".btn-close-modal");

  document.addEventListener("click", (e) => {
    const btn = e.target.closest(".btn-quick-view");
    if (btn) {
      const id = btn.getAttribute("data-product-id");
      openQuickView(id);
    }
  });

  if (closeBtn && modalOverlay) {
    closeBtn.addEventListener("click", () => modalOverlay.classList.remove("active"));
    modalOverlay.addEventListener("click", (e) => {
      if (e.target === modalOverlay) modalOverlay.classList.remove("active");
    });
  }
}

async function openQuickView(productId) {
  const modalOverlay = document.querySelector(".modal-overlay");
  const content = document.querySelector(".quick-view-card");
  if (!modalOverlay || !content) return;

  modalOverlay.classList.add("active");
  content.innerHTML = `
    <div style="grid-column: 1 / -1; padding: 4rem; text-align: center;">
      <i class="bi bi-arrow-clockwise spin-icon" style="font-size: 2rem; color: #4569E8;"></i>
      <p style="margin-top: 1rem; color: #64748B;">Fetching live product data from backend...</p>
    </div>
  `;

  try {
    const product = await ProductService.getProductById(productId);
    if (window.CustomerService) {
      CustomerService.recordProductView(product);
    }
    if (window.RecommendationService && AuthService && AuthService.isAuthenticated()) {
      RecommendationService.recordInteraction(product.id, "VIEW", "quick_view").catch(() => {});
    }

    const specsList = product.specs && Object.keys(product.specs).length > 0
      ? Object.entries(product.specs).map(([key, val]) => `
        <div style="display: flex; justify-content: space-between; padding: 0.35rem 0; border-bottom: 1px dashed #E2E8F0; font-size: 0.85rem;">
          <span style="color: #64748B;">${UIState.escapeHTML(key)}:</span>
          <span style="font-weight: 600; color: #1E293B;">${UIState.escapeHTML(val)}</span>
        </div>
      `).join("")
      : '<div style="font-size: 0.85rem; color: #94A3B8;">Detailed specs available on product page.</div>';

    const safeImg = UIState.safeUrl(product.image);
    const safeName = UIState.escapeHTML(product.name);

    content.innerHTML = `
      <button class="btn-close-modal" type="button"><i class="bi bi-x-lg"></i></button>
      <div class="modal-media-col">
        ${safeImg
          ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" style="max-height: 280px; object-fit: contain; border-radius: 12px;">`
          : `<div style="height: 220px; display:flex; align-items:center; justify-content:center; background:#F8FAFC; border-radius:12px; color:#94A3B8; font-size:3rem;"><i class="bi bi-box-seam"></i></div>`}
      </div>
      <div class="modal-info-col">
        <span style="font-size: 0.75rem; text-transform: uppercase; font-weight: 700; color: #4569E8; letter-spacing: 0.05em; margin-bottom: 0.4rem;">
          ${UIState.escapeHTML(product.categoryName || "Product")}
        </span>
        <h2 style="font-family: 'Outfit', sans-serif; font-size: 1.5rem; font-weight: 700; color: #101B36; margin-bottom: 0.6rem; line-height: 1.3;">
          ${safeName}
        </h2>
        <div style="display: flex; align-items: center; gap: 0.5rem; margin-bottom: 1rem;">
          ${UIState.renderStars(product.rating || 0)}
          <span style="font-size: 0.82rem; color: #64748B;">(${Number(product.reviewsCount || 0)} reviews)</span>
        </div>
        <div style="display: flex; align-items: baseline; gap: 0.75rem; margin-bottom: 1.25rem;">
          <span style="font-size: 1.6rem; font-weight: 800; color: #101B36; font-family: 'Outfit';">
            ${UIState.formatINR(product.price)}
          </span>
          ${product.originalPrice ? `<span style="text-decoration: line-through; color: #94A3B8; font-size: 1rem;">${UIState.formatINR(product.originalPrice)}</span>` : ""}
        </div>
        <p style="font-size: 0.9rem; color: #475569; line-height: 1.6; margin-bottom: 1.25rem;">
          ${UIState.escapeHTML(product.description || "No description provided.")}
        </p>
        <div style="background: #F8FAFC; padding: 1rem; border-radius: 10px; margin-bottom: 1.5rem;">
          <h4 style="font-size: 0.85rem; font-weight: 700; color: #101B36; margin-bottom: 0.5rem; text-transform: uppercase;">
            Specifications
          </h4>
          ${specsList}
        </div>
        <div style="display: flex; gap: 0.75rem; margin-top: auto;">
          <button class="btn-modal-add-cart btn-primary" type="button" data-product-id="${UIState.escapeHTML(product.id)}" ${product.inStock ? "" : "disabled"} style="flex: 1; justify-content: center; padding: 0.75rem;">
            <i class="bi bi-cart-plus-fill"></i> ${product.inStock ? "Add to Cart" : "Out of Stock"}
          </button>
          <a href="product-details.html?id=${encodeURIComponent(product.id)}" class="btn-secondary" style="padding: 0.75rem 1rem;">Details</a>
        </div>
      </div>
    `;

    content.querySelector(".btn-close-modal").addEventListener("click", () => modalOverlay.classList.remove("active"));
  } catch (error) {
    content.innerHTML = `
      <div style="grid-column: 1 / -1; padding: 3rem; text-align: center;">
        <button class="btn-close-modal" type="button"><i class="bi bi-x-lg"></i></button>
        <div style="color: #EF4444; font-size: 2.5rem; margin-bottom: 1rem;"><i class="bi bi-exclamation-octagon"></i></div>
        <h3>Product Details Unavailable</h3>
        <p style="color: #64748B; margin-top: 0.5rem;">${UIState.escapeHTML(error.message)}</p>
      </div>
    `;
    content.querySelector(".btn-close-modal").addEventListener("click", () => modalOverlay.classList.remove("active"));
  }
}

window.openQuickView = openQuickView;
window.syncGlobalAuthHeader = syncGlobalAuthHeader;
