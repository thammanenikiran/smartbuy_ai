/**
 * SMARTBUY AI - Production Admin Service
 * Communicates strictly with ROLE_ADMIN-protected Java Spring Boot endpoints.
 * Zero mock data, fake metrics, or nonexistent endpoints.
 */

const AdminService = {
  // 1. HEALTH & ANALYTICS
  async checkHealth() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.HEALTH.APP, {}, { skipAuth: true });
  },

  async getDashboard() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.DASHBOARD);
  },

  async getSalesAnalytics() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ANALYTICS_SALES);
  },

  async getCustomerAnalytics() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ANALYTICS_CUSTOMERS);
  },

  async getDeliveryAnalytics() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ANALYTICS_DELIVERY);
  },

  async getRecommendationAnalytics() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ANALYTICS_RECOMMENDATIONS);
  },

  async getOfflineRecommendationEvaluation() {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ANALYTICS_RECOMMENDATIONS_OFFLINE);
  },

  async getAuditLogs(page = 0, size = 20) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.AUDIT_LOGS, { page, size });
    return ApiService.normalizePage(res);
  },

  // 2. PRODUCTS, CATEGORIES, BRANDS & INVENTORY
  async getProducts(params = {}) {
    const queryParams = {
      page: params.page ?? 0,
      size: params.size ?? 100,
      archived: params.archived ?? false,
      sort: "createdAt,desc"
    };
    if (params.active !== undefined && params.active !== null) queryParams.active = params.active;
    if (params.categoryId) queryParams.categoryId = params.categoryId;
    if (params.brandId) queryParams.brandId = params.brandId;
    if (params.query || params.search) queryParams.query = params.query || params.search;
    const raw = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.PRODUCTS, queryParams);
    return ApiService.normalizePage(raw);
  },

  async uploadImage(file) {
    if (!API_CONFIG.IS_BACKEND_CONFIGURED) {
      throw new Error(API_CONFIG.UNAVAILABLE_MESSAGE);
    }
    const formData = new FormData();
    formData.append("file", file);
    const token = window.AuthService && typeof AuthService.getAccessToken === "function"
      ? AuthService.getAccessToken()
      : null;
    const response = await fetch(`${API_CONFIG.BASE_URL}${API_CONFIG.ENDPOINTS.ADMIN.UPLOAD_IMAGE}`, {
      method: "POST",
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: formData
    });
    const json = await response.json().catch(() => ({}));
    if (!response.ok || json.success === false) {
      throw new Error(json.message || "Image upload failed");
    }
    return ApiService.unwrap(json);
  },

  async getProductById(id) {
    return await ProductService.getProductById(id);
  },

  async createProduct(productData) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.CREATE_PRODUCT, productData);
  },

  async updateProduct(id, productData) {
    return await ApiService.put(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_PRODUCT(id), productData);
  },

  async archiveProduct(id) {
    return await ApiService.delete(API_CONFIG.ENDPOINTS.ADMIN.ARCHIVE_PRODUCT(id));
  },

  async restoreProduct(id) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.RESTORE_PRODUCT(id), {});
  },

  async getCategories() {
    return await ProductService.getCategories();
  },

  async createCategory(categoryData) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.CREATE_CATEGORY, categoryData);
  },

  async updateCategory(id, categoryData) {
    return await ApiService.put(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_CATEGORY(id), categoryData);
  },

  async getBrands() {
    return await ProductService.getBrands();
  },

  async createBrand(brandData) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.CREATE_BRAND, brandData);
  },

  async getLowStockInventory(threshold = 10, page = 0, size = 50) {
    const list = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.INVENTORY_LOW_STOCK, {
      threshold,
      page,
      size
    });
    return (Array.isArray(list) ? list : []).map(p => ProductService.normalizeProduct(p)).filter(Boolean);
  },

  async updateStock(productId, quantityChange, reason = "Admin inventory adjustment") {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_STOCK(productId), {
      quantityChange: Number(quantityChange),
      reason: reason || "Admin inventory adjustment"
    });
  },

  // 3. ORDERS & SHIPMENTS
  async getAdminOrders(params = {}) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ORDERS, {
      page: params.page ?? 0,
      size: params.size ?? 25,
      sort: params.sort || "createdAt,desc"
    });
    return ApiService.normalizePage(res);
  },

  async getOrderById(id) {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.ORDER_BY_ID(id));
  },

  async updateOrderStatus(orderId, status, comment = "") {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_ORDER_STATUS(orderId), {
      status,
      comment: comment || null
    });
  },

  async getOrderTracking(orderId) {
    return await ApiService.get(API_CONFIG.ENDPOINTS.ORDERS.TRACKING(orderId));
  },

  async createShipment(orderId, carrierName = "SmartBuy Express", estimatedDeliveryDays = 3) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.CREATE_SHIPMENT, {
      orderId: Number(orderId),
      carrierName: carrierName || "SmartBuy Express",
      estimatedDeliveryDays: Number(estimatedDeliveryDays) || 3
    });
  },

  async updateShipmentStatus(shipmentId, status, location, description = "") {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_SHIPMENT_STATUS(shipmentId), {
      status,
      location: location || "SmartBuy Logistics Hub",
      description: description || `Shipment status updated to ${status}`
    });
  },

  // 4. CUSTOMERS & ADMIN PROVISIONING
  async getAdminCustomers(params = {}) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.CUSTOMERS, {
      page: params.page ?? 0,
      size: params.size ?? 25,
      sort: params.sort || "createdAt,desc"
    });
    return ApiService.normalizePage(res);
  },

  async updateCustomerStatus(customerId, active) {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_CUSTOMER_STATUS(customerId), {
      active: Boolean(active)
    });
  },

  async createAdminUser(adminData) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.CREATE_ADMIN, adminData);
  },

  // 5. COMPLAINTS
  async getComplaints(params = {}) {
    const query = {
      page: params.page ?? 0,
      size: params.size ?? 25,
      sort: params.sort || "createdAt,desc"
    };
    if (params.status) query.status = params.status;
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.COMPLAINTS, query);
    return ApiService.normalizePage(res);
  },

  async getComplaintById(id) {
    return await ApiService.get(API_CONFIG.ENDPOINTS.COMPLAINTS.BY_ID(id));
  },

  async updateComplaintStatus(id, status) {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_COMPLAINT_STATUS(id), { status });
  },

  async replyToComplaint(id, message) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.REPLY_COMPLAINT(id), {
      message: message.trim()
    });
  },

  // 6. COUPONS
  async getCoupons() {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ADMIN.COUPONS);
    return Array.isArray(res) ? res : [];
  },

  async createCoupon(couponData) {
    return await ApiService.post(API_CONFIG.ENDPOINTS.ADMIN.COUPONS, couponData);
  },

  async updateCouponStatus(id, active) {
    return await ApiService.patch(API_CONFIG.ENDPOINTS.ADMIN.UPDATE_COUPON_STATUS(id), {
      active: Boolean(active)
    });
  }
};

window.AdminService = AdminService;
