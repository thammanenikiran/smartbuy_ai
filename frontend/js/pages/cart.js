/**
 * SMARTBUY AI - Full Cart & Coupon Page Controller
 * Directly connects to /api/cart, /api/cart/items/{id}, and /api/cart/coupon.
 */

const CartPage = {
  async init() {
    await this.loadCart();
    this.initPromoCode();

    window.addEventListener("smartbuy:cart-updated", (e) => {
      this.renderCart(e.detail);
    });
  },

  async loadCart() {
    const container = document.getElementById("full-cart-container");
    if (!container) return;

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      UIState.renderUnauthorized(container, {
        title: "Sign In to View Your Cart",
        message: "Please sign in to access your persistent backend shopping cart and apply promotional coupons.",
        loginUrl: "login.html?redirect=cart.html"
      });
      return;
    }

    container.innerHTML = `
      <div style="padding: 5rem 0; text-align: center;">
        <i class="bi bi-arrow-clockwise spin-icon" style="font-size: 2.5rem; color: #4569E8;"></i>
        <p style="margin-top: 1rem; color: #64748B;">Fetching live cart from backend server...</p>
      </div>
    `;

    try {
      const cart = await CartService.fetchCart();
      this.renderCart(cart);
    } catch (err) {
      UIState.renderError(container, {
        title: "Unable to Load Shopping Cart",
        error: err,
        retryCallback: () => this.loadCart()
      });
    }
  },

  renderCart(cart) {
    const container = document.getElementById("full-cart-container");
    if (!container) return;

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      UIState.renderUnauthorized(container, {
        title: "Sign In to View Your Cart",
        message: "Please sign in to access your persistent backend shopping cart.",
        loginUrl: "login.html?redirect=cart.html"
      });
      return;
    }

    if (!cart || !cart.items || cart.items.length === 0) {
      container.innerHTML = `
        <div class="ui-state-container">
          <div class="ui-state-card">
            <div class="ui-state-icon empty"><i class="bi bi-cart-x"></i></div>
            <h3 class="ui-state-title">Your Shopping Cart is Empty</h3>
            <p class="ui-state-desc">You have no items in your shopping cart yet.</p>
            <a href="products.html" class="btn-state-action">
              <span>Explore Products</span>
              <i class="bi bi-arrow-right"></i>
            </a>
          </div>
        </div>
      `;
      return;
    }

    const items = cart.items;
    const subtotal = Number(cart.subtotal || 0);
    const couponDiscount = Number(cart.couponDiscount || 0);
    const delivery = Number(cart.deliveryCharge ?? cart.deliveryFee ?? 0);
    const taxAmount = Number(cart.taxAmount || 0);
    const total = Number(cart.finalPayableAmount ?? cart.totalAmount ?? 0);

    container.innerHTML = `
      <div class="cart-layout-grid" style="display: grid; grid-template-columns: 1fr 380px; gap: 2.5rem; align-items: flex-start;">
        <div style="background: #FFFFFF; border-radius: var(--radius-lg); border: 1px solid #E2E8F0; padding: 2rem; box-shadow: var(--shadow-sm);">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 1.5rem; padding-bottom: 1rem; border-bottom: 1px solid #E2E8F0;">
            <h3 style="font-family: 'Outfit'; font-size: 1.3rem; font-weight: 700; color: #101B36;">
              Cart Items (${Number(cart.totalItems || items.length)})
            </h3>
            <button id="btn-clear-cart" type="button" style="color: #EF4444; font-size: 0.85rem; font-weight: 600; cursor: pointer; display: flex; align-items: center; gap: 0.35rem;">
              <i class="bi bi-trash"></i> Clear All
            </button>
          </div>

          <div class="cart-items-list" style="display: flex; flex-direction: column; gap: 1.25rem;">
            ${items.map(item => {
              const safeName = UIState.escapeHTML(item.productName);
              const safeImg = UIState.safeUrl(item.primaryImageUrl || item.productImage);
              return `
                <div class="cart-page-item-row" style="display: grid; grid-template-columns: 90px 1fr auto auto; gap: 1.5rem; align-items: center; padding-bottom: 1.25rem; border-bottom: 1px solid #F1F5F9;">
                  ${safeImg
                    ? `<img src="${UIState.escapeHTML(safeImg)}" alt="${safeName}" style="width: 90px; height: 90px; object-fit: contain; background: #F8FAFC; border-radius: 10px; padding: 0.4rem;">`
                    : `<div style="width:90px;height:90px;display:flex;align-items:center;justify-content:center;background:#F8FAFC;border-radius:10px;color:#94A3B8;font-size:1.75rem;"><i class="bi bi-box"></i></div>`}
                  <div>
                    <h4 style="font-size: 1.05rem; font-weight: 700; color: #101B36; margin-bottom: 0.3rem;">
                      <a href="product-details.html?id=${encodeURIComponent(item.productId)}">${safeName}</a>
                    </h4>
                    <div style="font-size: 0.82rem; color: #64748B;">SKU: ${UIState.escapeHTML(item.sku || "")} • Stock: ${Number(item.availableStock ?? 0)}</div>
                    <div style="font-size: 1.1rem; font-weight: 800; color: #4569E8; font-family: 'Outfit'; margin-top: 0.4rem;">
                      ${UIState.formatINR(item.effectivePrice ?? item.unitPrice)}
                    </div>
                  </div>

                  <div class="details-qty-picker" style="height: 38px;">
                    <button class="qty-picker-btn btn-cart-dec" type="button" data-id="${UIState.escapeHTML(item.id)}" style="height: 38px;"><i class="bi bi-dash"></i></button>
                    <span class="qty-picker-val" style="min-width: 32px; font-size: 0.9rem;">${Number(item.quantity)}</span>
                    <button class="qty-picker-btn btn-cart-inc" type="button" data-id="${UIState.escapeHTML(item.id)}" style="height: 38px;"><i class="bi bi-plus"></i></button>
                  </div>

                  <button class="btn-remove-full-cart" type="button" data-id="${UIState.escapeHTML(item.id)}" style="color: #94A3B8; font-size: 1.25rem; cursor: pointer; padding: 0.5rem;" title="Remove from cart">
                    <i class="bi bi-trash"></i>
                  </button>
                </div>
              `;
            }).join("")}
          </div>
        </div>

        <div style="background: #FFFFFF; border-radius: var(--radius-lg); border: 1px solid #E2E8F0; padding: 2rem; box-shadow: var(--shadow-sm); position: sticky; top: calc(var(--header-height) + 20px);">
          <h3 style="font-family: 'Outfit'; font-size: 1.25rem; font-weight: 700; color: #101B36; margin-bottom: 1.5rem; padding-bottom: 1rem; border-bottom: 1px solid #E2E8F0;">
            Order Summary
          </h3>

          <div style="display: flex; flex-direction: column; gap: 0.75rem; margin-bottom: 1.5rem;">
            <div style="display: flex; justify-content: space-between; font-size: 0.92rem; color: #64748B;">
              <span>Items Subtotal</span>
              <span style="font-weight: 600; color: #101B36;">${UIState.formatINR(subtotal)}</span>
            </div>
            ${couponDiscount > 0 ? `
              <div style="display: flex; justify-content: space-between; font-size: 0.92rem; color: #059669;">
                <span>Coupon (${UIState.escapeHTML(cart.couponCode)})</span>
                <span style="font-weight: 700;">-${UIState.formatINR(couponDiscount)}</span>
              </div>
            ` : ""}
            <div style="display: flex; justify-content: space-between; font-size: 0.92rem; color: #64748B;">
              <span>Delivery Charge</span>
              <span style="font-weight: 600; color: ${delivery === 0 ? "#059669" : "#101B36"};">
                ${delivery === 0 ? "FREE" : UIState.formatINR(delivery)}
              </span>
            </div>
            ${taxAmount > 0 ? `
              <div style="display: flex; justify-content: space-between; font-size: 0.92rem; color: #64748B;">
                <span>Tax</span>
                <span style="font-weight: 600; color: #101B36;">${UIState.formatINR(taxAmount)}</span>
              </div>
            ` : ""}
            <div style="display: flex; justify-content: space-between; font-size: 1.2rem; font-weight: 800; color: #101B36; font-family: 'Outfit'; padding-top: 1rem; border-top: 1px solid #E2E8F0;">
              <span>Grand Total</span>
              <span style="color: #4569E8;">${UIState.formatINR(total)}</span>
            </div>
          </div>

          <div style="margin-bottom: 1.5rem;">
            <div style="display: flex; gap: 0.5rem;">
              <input type="text" id="cart-promo-input" value="${UIState.escapeHTML(cart.couponCode || "")}" placeholder="Enter coupon code" class="auth-input" style="padding: 0.6rem 0.85rem; font-size: 0.85rem;">
              <button id="btn-apply-promo" type="button" class="btn-hero-secondary" style="padding: 0.6rem 1rem; font-size: 0.85rem; white-space: nowrap;">Apply</button>
            </div>
            ${cart.couponCode ? `
              <button id="btn-remove-promo" type="button" style="margin-top:0.5rem; font-size:0.8rem; color:#DC2626; font-weight:600; cursor:pointer;">
                <i class="bi bi-x-circle"></i> Remove coupon (${UIState.escapeHTML(cart.couponCode)})
              </button>
            ` : ""}
          </div>

          <a href="checkout.html" class="btn-cart-checkout" style="padding: 0.9rem; justify-content: center; width: 100%;">
            <span>Proceed to Checkout</span>
            <i class="bi bi-arrow-right"></i>
          </a>
        </div>
      </div>
    `;

    container.querySelectorAll(".btn-cart-inc").forEach(btn => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-id");
        const current = items.find(i => String(i.id) === String(id));
        if (current) {
          try { await CartService.updateQuantity(id, current.quantity + 1); }
          catch (err) { UIState.showToast(err.message || "Update failed", "error"); }
        }
      });
    });

    container.querySelectorAll(".btn-cart-dec").forEach(btn => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-id");
        const current = items.find(i => String(i.id) === String(id));
        if (current) {
          try { await CartService.updateQuantity(id, current.quantity - 1); }
          catch (err) { UIState.showToast(err.message || "Update failed", "error"); }
        }
      });
    });

    container.querySelectorAll(".btn-remove-full-cart").forEach(btn => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-id");
        try { await CartService.removeItem(id); }
        catch (err) { UIState.showToast(err.message || "Remove failed", "error"); }
      });
    });

    const clearBtn = container.querySelector("#btn-clear-cart");
    if (clearBtn) {
      clearBtn.addEventListener("click", async () => {
        if (confirm("Are you sure you want to clear your entire cart?")) {
          await CartService.clearCart();
        }
      });
    }
  },

  initPromoCode() {
    document.addEventListener("click", async (e) => {
      if (e.target.id === "btn-apply-promo" || e.target.closest("#btn-apply-promo")) {
        const input = document.getElementById("cart-promo-input");
        const code = input ? input.value.trim().toUpperCase() : "";
        if (!code) {
          UIState.showToast("Please enter a coupon code.", "warning");
          return;
        }
        try {
          await CartService.applyCoupon(code);
          UIState.showToast(`Coupon ${code} applied!`, "success", "bi-tag-fill");
        } catch (err) {
          UIState.showToast(err.message || "Invalid or expired coupon.", "error", "bi-exclamation-triangle");
        }
      } else if (e.target.id === "btn-remove-promo" || e.target.closest("#btn-remove-promo")) {
        try {
          await CartService.removeCoupon();
          UIState.showToast("Coupon removed.", "info");
        } catch (err) {
          UIState.showToast(err.message || "Failed to remove coupon.", "error");
        }
      }
    });
  }
};

window.CartPage = CartPage;
