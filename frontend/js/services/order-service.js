/**
 * SMARTBUY AI - Production Order, COD Payment & Delivery Tracking Service
 * Communicates strictly with Spring Boot /api/orders, /api/payments, and /api/shipments.
 */

const OrderService = {
  generateIdempotencyKey() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      return window.crypto.randomUUID();
    }
    return `sb-idem-${Date.now()}-${Math.random().toString(16).slice(2)}`;
  },

  /**
   * Places a COD order via POST /api/orders/checkout.
   */
  async checkout({ deliveryAddressId, paymentMethod = "COD", notes = "", idempotencyKey = null }) {
    if (!deliveryAddressId) {
      throw new Error("Delivery address selection is required.");
    }
    const normalizedMethod = String(paymentMethod || "").trim().toUpperCase();
    if (normalizedMethod !== "COD" && normalizedMethod !== "CASH_ON_DELIVERY") {
      throw new Error("Online payments are temporarily disabled until payment gateway configuration is complete. Please select Cash on Delivery (COD).");
    }

    const key = idempotencyKey || this.generateIdempotencyKey();
    return await ApiService.post(
      API_CONFIG.ENDPOINTS.ORDERS.CHECKOUT,
      {
        deliveryAddressId: Number(deliveryAddressId),
        paymentMethod: "COD",
        idempotencyKey: key,
        notes: notes ? notes.trim() : null
      },
      {
        headers: {
          "X-Idempotency-Key": key
        }
      }
    );
  },

  async initiatePayment(orderId) {
    if (!orderId) throw new Error("Order ID is required.");
    return await ApiService.post(API_CONFIG.ENDPOINTS.PAYMENTS.INITIATE, {
      orderId: Number(orderId)
    });
  },

  async getOrders(params = {}) {
    const res = await ApiService.get(API_CONFIG.ENDPOINTS.ORDERS.LIST, {
      page: params.page ?? 0,
      size: params.size ?? 20,
      sort: params.sort || "createdAt,desc"
    });
    return ApiService.normalizePage(res);
  },

  async getOrderById(orderId) {
    if (!orderId) throw new Error("Order ID is required.");
    return await ApiService.get(API_CONFIG.ENDPOINTS.ORDERS.BY_ID(orderId));
  },

  async cancelOrder(orderId, reason = "Customer requested cancellation") {
    if (!orderId) throw new Error("Order ID is required.");
    return await ApiService.post(API_CONFIG.ENDPOINTS.ORDERS.CANCEL(orderId), {
      reason: reason || "Customer requested cancellation"
    });
  },

  async requestReturn(orderId, reason) {
    if (!orderId) throw new Error("Order ID is required.");
    if (!reason || reason.trim().length < 5) {
      throw new Error("Return reason must be at least 5 characters.");
    }
    return await ApiService.post(API_CONFIG.ENDPOINTS.ORDERS.RETURN(orderId), {
      reason: reason.trim()
    });
  },

  async getDeliveryTracking(orderId) {
    if (!orderId) throw new Error("Order ID is required for tracking.");
    return await ApiService.get(API_CONFIG.ENDPOINTS.ORDERS.TRACKING(orderId));
  },

  async getShipmentById(shipmentId) {
    if (!shipmentId) throw new Error("Shipment ID is required.");
    return await ApiService.get(API_CONFIG.ENDPOINTS.SHIPMENTS.BY_ID(shipmentId));
  }
};

window.OrderService = OrderService;
