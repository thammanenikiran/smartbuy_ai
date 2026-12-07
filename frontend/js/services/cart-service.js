/**
 * SMARTBUY AI - Production Cart & Coupon Service
 * Communicates directly with Spring Boot /api/cart endpoints.
 * Prices, coupon discounts, delivery charges, and totals are computed strictly on the backend.
 */

const CartService = {
  _emptyCart() {
    return {
      cartId: null,
      items: [],
      totalItems: 0,
      itemCount: 0,
      subtotal: 0,
      couponCode: null,
      couponDiscount: 0,
      deliveryCharge: 0,
      deliveryFee: 0,
      taxAmount: 0,
      finalPayableAmount: 0,
      totalAmount: 0
    };
  },

  _cart: null,

  getCartData() {
    return this._cart || this._emptyCart();
  },

  async fetchCart() {
    if (!window.AuthService || !AuthService.isAuthenticated()) {
      this._cart = this._emptyCart();
      window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
      return this._cart;
    }

    try {
      const data = await ApiService.get(API_CONFIG.ENDPOINTS.CART.GET);
      this._cart = this._normalizeCart(data);
    } catch (err) {
      if (err && (err.isUnauthorized || err.isForbidden)) {
        this._cart = this._emptyCart();
      } else {
        throw err;
      }
    } finally {
      window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this.getCartData() }));
    }
    return this.getCartData();
  },

  async addItem(productId, quantity = 1) {
    if (!productId) throw new Error("Product ID is required.");

    const updatedCart = await ApiService.post(API_CONFIG.ENDPOINTS.CART.ADD_ITEM, {
      productId: Number(productId),
      quantity: Math.max(1, Number(quantity) || 1)
    });
    this._cart = this._normalizeCart(updatedCart);

    // Record CART interaction in AI recommendation engine (best-effort)
    if (window.RecommendationService && typeof RecommendationService.recordInteraction === "function") {
      RecommendationService.recordInteraction(Number(productId), "CART", "storefront").catch(() => {});
    }

    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  async updateQuantity(cartItemId, quantity) {
    if (!cartItemId) throw new Error("Cart item ID is required.");
    if (Number(quantity) <= 0) {
      return await this.removeItem(cartItemId);
    }

    const updatedCart = await ApiService.put(
      API_CONFIG.ENDPOINTS.CART.UPDATE_ITEM(cartItemId),
      { quantity: Number(quantity) }
    );
    this._cart = this._normalizeCart(updatedCart);

    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  async removeItem(cartItemId) {
    if (!cartItemId) throw new Error("Cart item ID is required.");

    const updatedCart = await ApiService.delete(API_CONFIG.ENDPOINTS.CART.REMOVE_ITEM(cartItemId));
    this._cart = this._normalizeCart(updatedCart);

    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  async clearCart() {
    await ApiService.delete(API_CONFIG.ENDPOINTS.CART.CLEAR);
    this._cart = this._emptyCart();
    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  async applyCoupon(couponCode) {
    if (!couponCode || !couponCode.trim()) {
      throw new Error("Coupon code is required.");
    }
    const updatedCart = await ApiService.post(API_CONFIG.ENDPOINTS.CART.APPLY_COUPON, {
      couponCode: couponCode.trim().toUpperCase()
    });
    this._cart = this._normalizeCart(updatedCart);
    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  async removeCoupon() {
    const updatedCart = await ApiService.delete(API_CONFIG.ENDPOINTS.CART.REMOVE_COUPON);
    this._cart = this._normalizeCart(updatedCart);
    window.dispatchEvent(new CustomEvent("smartbuy:cart-updated", { detail: this._cart }));
    return this._cart;
  },

  _normalizeCart(raw) {
    if (!raw || typeof raw !== "object") return this._emptyCart();

    const items = (Array.isArray(raw.items) ? raw.items : []).map(item => ({
      ...item,
      id: item.id,
      productId: item.productId,
      productName: item.productName || item.name || "",
      unitPrice: Number(item.effectivePrice ?? item.unitPrice ?? 0),
      baseUnitPrice: Number(item.unitPrice ?? 0),
      effectivePrice: Number(item.effectivePrice ?? item.unitPrice ?? 0),
      quantity: Number(item.quantity ?? 1),
      itemSubtotal: Number(item.itemSubtotal ?? 0),
      productImage: item.primaryImageUrl || "",
      image: item.primaryImageUrl || ""
    }));

    const count = items.reduce((acc, curr) => acc + (curr.quantity || 1), 0);
    const subtotal = Number(raw.subtotal ?? 0);
    const couponDiscount = Number(raw.couponDiscount ?? 0);
    const deliveryCharge = Number(raw.deliveryCharge ?? 0);
    const taxAmount = Number(raw.taxAmount ?? 0);
    const finalPayableAmount = Number(raw.finalPayableAmount ?? (subtotal - couponDiscount + deliveryCharge + taxAmount));

    return {
      cartId: raw.cartId ?? null,
      items,
      totalItems: Number(raw.totalItems ?? count),
      itemCount: Number(raw.totalItems ?? count),
      subtotal,
      couponCode: raw.couponCode || null,
      couponDiscount,
      deliveryCharge,
      deliveryFee: deliveryCharge,
      taxAmount,
      finalPayableAmount,
      totalAmount: finalPayableAmount
    };
  }
};

window.CartService = CartService;
