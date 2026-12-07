/**
 * SMARTBUY AI - Customer Profile, Address, Preferences, Wishlist & Complaints Service
 * Connects strictly to Spring Boot /api/customers/me, /api/wishlist, and /api/complaints.
 */

const CustomerService = {
  _wishlistCache: [],

  // =========================================================================
  // 1. PROFILE, ADDRESSES, PREFERENCES & SEARCH HISTORY
  // =========================================================================
  async getProfile() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.PROFILE);
  },

  async updateProfile(fullName, phoneNumber) {
    const payload = { fullName: fullName.trim() };
    if (phoneNumber && phoneNumber.trim()) {
      payload.phoneNumber = phoneNumber.trim();
    }
    return await ApiService.put(API_CONFIG.ENDPOINTS.CUSTOMER.PROFILE, payload);
  },

  async deactivateAccount() {
    return await ApiService.post(API_CONFIG.ENDPOINTS.CUSTOMER.DEACTIVATE, {});
  },

  async getAddresses() {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.ADDRESSES);
    return Array.isArray(res) ? res : [];
  },

  async createAddress(addressPayload) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.CUSTOMER.ADDRESSES, addressPayload);
  },

  async updateAddress(addressId, addressPayload) {
    return await ApiService.put(API_CONFIG.ENDPOINTS.CUSTOMER.ADDRESS_BY_ID(addressId), addressPayload);
  },

  async deleteAddress(addressId) {
    return await ApiService.delete(API_CONFIG.ENDPOINTS.CUSTOMER.ADDRESS_BY_ID(addressId));
  },

  async getPreferences() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.PREFERENCES);
  },

  async updatePreferences(prefPayload) {
    return await ApiService.put(API_CONFIG.ENDPOINTS.CUSTOMER.PREFERENCES, prefPayload);
  },

  async getSearchHistory(limit = 10) {
    if (!window.AuthService || !AuthService.isAuthenticated()) return [];
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.SEARCH_HISTORY, { limit });
    return Array.isArray(res) ? res : [];
  },

  async recordSearch(query) {
    if (!window.AuthService || !AuthService.isAuthenticated() || !query || !query.trim()) return;
    return await ApiService.post(API_CONFIG.ENDPOINTS.CUSTOMER.SEARCH_HISTORY, { query: query.trim() });
  },

  // =========================================================================
  // 2. WISHLIST (DATABASE BACKED WHEN AUTHENTICATED)
  // =========================================================================
  async fetchWishlist() {
    if (!window.AuthService || !AuthService.isAuthenticated()) {
      this._wishlistCache = [];
      window.dispatchEvent(new CustomEvent("smartbuy:wishlist-updated", {
        detail: { count: 0, items: [] }
      }));
      return [];
    }

    const items = await ApiService.get(API_CONFIG.ENDPOINTS.WISHLIST.GET);
    this._wishlistCache = (Array.isArray(items) ? items : []).map(item => ({
      ...item,
      wishlistItemId: item.id,
      id: item.productId,
      productId: item.productId,
      name: item.productName || item.name || "",
      price: Number(item.effectivePrice ?? item.price ?? 0),
      originalPrice: Number(item.price ?? 0) > Number(item.effectivePrice ?? item.price ?? 0) ? Number(item.price) : null,
      image: item.primaryImageUrl || ""
    }));

    window.dispatchEvent(new CustomEvent("smartbuy:wishlist-updated", {
      detail: { count: this._wishlistCache.length, items: this._wishlistCache }
    }));
    return this._wishlistCache;
  },

  getWishlist() {
    return this._wishlistCache;
  },

  isInWishlist(productId) {
    if (!productId) return false;
    return this._wishlistCache.some(item => String(item.productId) === String(productId));
  },

  async toggleWishlist(product) {
    if (!product || !(product.id || product.productId)) return false;
    const productId = Number(product.productId || product.id);

    if (!window.AuthService || !AuthService.isAuthenticated()) {
      const err = new Error("Please sign in to save items to your wishlist.");
      err.isUnauthorized = true;
      throw err;
    }

    const existing = this._wishlistCache.find(item => Number(item.productId) === productId);
    let isAdded = false;

    if (existing) {
      await ApiService.delete(API_CONFIG.ENDPOINTS.WISHLIST.REMOVE(existing.wishlistItemId));
      isAdded = false;
    } else {
      await ApiService.post(API_CONFIG.ENDPOINTS.WISHLIST.ADD, { productId });
      isAdded = true;
      if (window.RecommendationService) {
        RecommendationService.recordInteraction(productId, "WISHLIST", "wishlist_toggle").catch(() => {});
      }
    }

    await this.fetchWishlist();
    return isAdded;
  },

  async removeWishlistItem(wishlistItemId) {
    if (!wishlistItemId) return;
    await ApiService.delete(API_CONFIG.ENDPOINTS.WISHLIST.REMOVE(wishlistItemId));
    await this.fetchWishlist();
  },

  // =========================================================================
  // 3. RECENTLY VIEWED PRODUCTS (BROWSER SESSION VIEW HISTORY)
  // =========================================================================
  getRecentlyViewed() {
    try {
      const data = window.sessionStorage.getItem("smartbuy_recently_viewed");
      return data ? JSON.parse(data) : [];
    } catch {
      return [];
    }
  },

  recordProductView(product) {
    if (!product || !product.id) return;
    let list = this.getRecentlyViewed();
    list = list.filter(item => String(item.id) !== String(product.id));
    list.unshift({
      id: product.id,
      name: product.name,
      price: product.effectivePrice ?? product.price,
      originalPrice: product.originalPrice ?? null,
      image: product.primaryImageUrl || product.image || "",
      category: product.categoryName || product.category || "",
      brand: product.brandName || product.brand || "",
      viewedAt: new Date().toISOString()
    });
    if (list.length > 8) list = list.slice(0, 8);

    try {
      window.sessionStorage.setItem("smartbuy_recently_viewed", JSON.stringify(list));
    } catch {
      // Ignore storage limits
    }

    window.dispatchEvent(new CustomEvent("smartbuy:recent-views-updated", {
      detail: { items: list }
    }));
  },

  clearRecentlyViewed() {
    try {
      window.sessionStorage.removeItem("smartbuy_recently_viewed");
    } catch {
      // Ignore
    }
    window.dispatchEvent(new CustomEvent("smartbuy:recent-views-updated", {
      detail: { items: [] }
    }));
  },

  // =========================================================================
  // 4. CUSTOMER COMPLAINTS (/api/complaints)
  // =========================================================================
  async createComplaint({ orderId = null, category, priority = "MEDIUM", title, description }) {
    const payload = {
      orderId: orderId ? Number(orderId) : null,
      category,
      priority,
      title: title.trim(),
      description: description.trim()
    };
    return await ApiService.post(API_CONFIG.ENDPOINTS.COMPLAINTS.CREATE, payload);
  },

  async getComplaints(page = 0, size = 10) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.COMPLAINTS.LIST, {
      page,
      size,
      sort: "createdAt,desc"
    });
    return ApiService.normalizePage(res);
  },

  async getComplaintById(complaintId) {
    return await ApiService.get(API_CONFIG.ENDPOINTS.COMPLAINTS.BY_ID(complaintId));
  },

  async replyToComplaint(complaintId, message) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.COMPLAINTS.MESSAGES(complaintId), {
      message: message.trim()
    });
  }
};

window.CustomerService = CustomerService;
