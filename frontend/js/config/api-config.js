/**
 * SMARTBUY AI - Central API Configuration
 * Strictly mapped to the live Java Spring Boot backend OpenAPI specification.
 * Supports local development, Docker Nginx reverse proxy, and static GitHub Pages hosting.
 */

// Optional build-time HTTPS backend URL injected by CI/CD when deployed (never hardcode localhost or fake URLs)
const SMARTBUY_DEPLOYED_API_URL = "";

function resolveSmartBuyApiConfig() {
  const hostname = (window.location.hostname || "").toLowerCase();
  const isGitHubPages = hostname === "github.io" || hostname.endsWith(".github.io");
  const isLocalHost = hostname === "localhost" || hostname === "127.0.0.1" || hostname === "[::1]";
  const isHttpsPage = window.location.protocol === "https:";

  const normalizeCandidate = (raw) => {
    if (!raw || typeof raw !== "string") return "";
    const trimmed = raw.trim().replace(/\/+$/, "");
    if (!trimmed) return "";
    try {
      const parsed = new URL(trimmed);
      const targetHost = parsed.hostname.toLowerCase();
      const targetIsLocal = targetHost === "localhost" || targetHost === "127.0.0.1" || targetHost === "[::1]";
      if (!isLocalHost && targetIsLocal) {
        return "";
      }
      if (isHttpsPage && parsed.protocol !== "https:") {
        return "";
      }
      if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
        return "";
      }
      return parsed.origin + parsed.pathname.replace(/\/+$/, "");
    } catch {
      return "";
    }
  };

  let storedOverride = "";
  try {
    storedOverride = window.localStorage.getItem("smartbuy_api_base_url") || "";
  } catch {
    storedOverride = "";
  }

  const configuredUrl =
    normalizeCandidate(window.__SMARTBUY_CONFIG__ && window.__SMARTBUY_CONFIG__.API_BASE_URL)
    || normalizeCandidate(SMARTBUY_DEPLOYED_API_URL)
    || normalizeCandidate(storedOverride);

  let baseUrl = configuredUrl;
  if (!baseUrl && !isGitHubPages) {
    baseUrl = (window.location.port === "5500" || window.location.port === "3000")
      ? "http://localhost:8080"
      : window.location.origin;
  }

  const basePath = isGitHubPages && window.location.pathname.toLowerCase().startsWith("/smartbuy_ai")
    ? "/smartbuy_ai"
    : "";

  return {
    baseUrl,
    isGitHubPages,
    isBackendConfigured: Boolean(baseUrl),
    basePath,
    unavailableMessage:
      "Backend service is unavailable. This GitHub Pages site serves the static storefront only; configure a live HTTPS SmartBuy AI Spring Boot backend URL to enable live catalog, authentication, cart, orders, and AI recommendations."
  };
}

const _resolvedApiEnv = resolveSmartBuyApiConfig();

const API_CONFIG = Object.freeze({
  // Configurable base URL for Java Spring Boot REST API (no trailing slash; empty on GitHub Pages until backend URL is configured)
  BASE_URL: _resolvedApiEnv.baseUrl,
  IS_STATIC_HOSTING: _resolvedApiEnv.isGitHubPages,
  IS_BACKEND_CONFIGURED: _resolvedApiEnv.isBackendConfigured,
  BASE_PATH: _resolvedApiEnv.basePath,
  UNAVAILABLE_MESSAGE: _resolvedApiEnv.unavailableMessage,

  // Default network request timeout in milliseconds
  TIMEOUT_MS: 15000,

  // REST API Endpoints Registry (100% aligned with Spring Boot OpenAPI /v3/api-docs)
  ENDPOINTS: Object.freeze({
    HEALTH: Object.freeze({
      APP: "/api/v1/health",
      ACTUATOR: "/actuator/health"
    }),

    AUTH: Object.freeze({
      REGISTER: "/api/auth/register",
      LOGIN: "/api/auth/login",
      REFRESH: "/api/auth/refresh",
      LOGOUT: "/api/auth/logout",
      CHANGE_PASSWORD: "/api/auth/change-password"
    }),

    CUSTOMER: Object.freeze({
      PROFILE: "/api/customers/me",
      DEACTIVATE: "/api/customers/me/deactivate",
      ADDRESSES: "/api/customers/me/addresses",
      ADDRESS_BY_ID: (id) => `/api/customers/me/addresses/${encodeURIComponent(id)}`,
      PREFERENCES: "/api/customers/me/preferences",
      SEARCH_HISTORY: "/api/customers/me/history/search"
    }),

    PRODUCTS: Object.freeze({
      LIST: "/api/products",
      SEARCH: "/api/products/search",
      BY_ID: (id) => `/api/products/${encodeURIComponent(id)}`,
      RELATED: (id) => `/api/products/${encodeURIComponent(id)}/related`,
      REVIEWS: (id) => `/api/products/${encodeURIComponent(id)}/reviews`
    }),

    CATEGORIES: Object.freeze({
      LIST: "/api/categories",
      BY_ID: (id) => `/api/categories/${encodeURIComponent(id)}`
    }),

    BRANDS: Object.freeze({
      LIST: "/api/brands",
      BY_ID: (id) => `/api/brands/${encodeURIComponent(id)}`
    }),

    WISHLIST: Object.freeze({
      GET: "/api/wishlist",
      ADD: "/api/wishlist/items",
      REMOVE: (itemId) => `/api/wishlist/items/${encodeURIComponent(itemId)}`
    }),

    CART: Object.freeze({
      GET: "/api/cart",
      ADD_ITEM: "/api/cart/items",
      UPDATE_ITEM: (itemId) => `/api/cart/items/${encodeURIComponent(itemId)}`,
      REMOVE_ITEM: (itemId) => `/api/cart/items/${encodeURIComponent(itemId)}`,
      CLEAR: "/api/cart",
      APPLY_COUPON: "/api/cart/coupon",
      REMOVE_COUPON: "/api/cart/coupon"
    }),

    ORDERS: Object.freeze({
      CHECKOUT: "/api/orders/checkout",
      LIST: "/api/orders",
      BY_ID: (id) => `/api/orders/${encodeURIComponent(id)}`,
      CANCEL: (id) => `/api/orders/${encodeURIComponent(id)}/cancel`,
      RETURN: (id) => `/api/orders/${encodeURIComponent(id)}/returns`,
      TRACKING: (orderId) => `/api/orders/${encodeURIComponent(orderId)}/tracking`
    }),

    SHIPMENTS: Object.freeze({
      BY_ID: (id) => `/api/shipments/${encodeURIComponent(id)}`
    }),

    PAYMENTS: Object.freeze({
      INITIATE: "/api/payments/initiate",
      VERIFY: "/api/payments/verify"
    }),

    RECOMMENDATIONS: Object.freeze({
      PERSONALIZED: "/api/recommendations/personalized",
      SIMILAR: (id) => `/api/recommendations/similar/${encodeURIComponent(id)}`,
      TRENDING: "/api/recommendations/trending",
      FREQUENTLY_BOUGHT_TOGETHER: (id) => `/api/recommendations/frequently-bought-together/${encodeURIComponent(id)}`,
      FEEDBACK: "/api/recommendations/feedback"
    }),

    INTERACTIONS: Object.freeze({
      RECORD: "/api/interactions"
    }),

    COMPLAINTS: Object.freeze({
      LIST: "/api/complaints",
      CREATE: "/api/complaints",
      BY_ID: (id) => `/api/complaints/${encodeURIComponent(id)}`,
      MESSAGES: (id) => `/api/complaints/${encodeURIComponent(id)}/messages`
    }),

    CHATBOT: Object.freeze({
      MESSAGE: "/api/chatbot/message",
      CONVERSATIONS: "/api/chatbot/conversations",
      CONVERSATION_BY_ID: (id) => `/api/chatbot/conversations/${encodeURIComponent(id)}`
    }),

    ADMIN: Object.freeze({
      DASHBOARD: "/api/admin/dashboard",
      ANALYTICS_SALES: "/api/admin/analytics/sales",
      ANALYTICS_CUSTOMERS: "/api/admin/analytics/customers",
      ANALYTICS_DELIVERY: "/api/admin/analytics/delivery",
      ANALYTICS_RECOMMENDATIONS: "/api/admin/analytics/recommendations",
      ANALYTICS_RECOMMENDATIONS_OFFLINE: "/api/admin/analytics/recommendations/offline",
      AUDIT_LOGS: "/api/admin/audit-logs",

      PRODUCTS: "/api/admin/products",
      UPLOAD_IMAGE: "/api/admin/images/upload",
      CREATE_PRODUCT: "/api/admin/products",
      UPDATE_PRODUCT: (id) => `/api/admin/products/${encodeURIComponent(id)}`,
      ARCHIVE_PRODUCT: (id) => `/api/admin/products/${encodeURIComponent(id)}`,
      RESTORE_PRODUCT: (id) => `/api/admin/products/${encodeURIComponent(id)}/restore`,

      CREATE_CATEGORY: "/api/admin/categories",
      UPDATE_CATEGORY: (id) => `/api/admin/categories/${encodeURIComponent(id)}`,
      CREATE_BRAND: "/api/admin/brands",

      INVENTORY_LOW_STOCK: "/api/admin/inventory",
      UPDATE_STOCK: (id) => `/api/admin/inventory/${encodeURIComponent(id)}`,

      CUSTOMERS: "/api/admin/customers",
      UPDATE_CUSTOMER_STATUS: (id) => `/api/admin/customers/${encodeURIComponent(id)}/status`,
      CREATE_ADMIN: "/api/admin/users/admin",

      ORDERS: "/api/admin/orders",
      ORDER_BY_ID: (id) => `/api/admin/orders/${encodeURIComponent(id)}`,
      UPDATE_ORDER_STATUS: (id) => `/api/admin/orders/${encodeURIComponent(id)}/status`,

      CREATE_SHIPMENT: "/api/admin/shipments",
      UPDATE_SHIPMENT_STATUS: (id) => `/api/admin/shipments/${encodeURIComponent(id)}/status`,

      COMPLAINTS: "/api/admin/complaints",
      UPDATE_COMPLAINT_STATUS: (id) => `/api/admin/complaints/${encodeURIComponent(id)}/status`,
      REPLY_COMPLAINT: (id) => `/api/admin/complaints/${encodeURIComponent(id)}/messages`,

      COUPONS: "/api/admin/coupons",
      UPDATE_COUPON_STATUS: (id) => `/api/admin/coupons/${encodeURIComponent(id)}/status`
    })
  })
});

window.API_CONFIG = API_CONFIG;
