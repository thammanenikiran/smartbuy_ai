/**
 * SMARTBUY AI - Centralized API Client Service
 * Supports GET, POST, PUT, PATCH, DELETE, JWT Bearer auth, automatic refresh-token
 * rotation on 401, request timeouts, loading state tracking, ApiResponse<T> unwrapping,
 * and Spring Data Page<T> normalization.
 */

class ApiError extends Error {
  constructor(message, status = 0, payload = null, isNetworkError = false) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.payload = payload;
    this.errorCode = payload && payload.errorCode ? payload.errorCode : null;
    this.errors = payload && Array.isArray(payload.errors) ? payload.errors : [];
    this.isNetworkError = isNetworkError;
    this.isServiceUnavailable = status === 503 || isNetworkError;
    this.isUnauthorized = status === 401;
    this.isForbidden = status === 403;
    this.isNotFound = status === 404;
    this.isServerError = status >= 500;
  }
}

const ApiService = {
  _activeRequests: 0,
  _refreshPromise: null,

  getActiveRequestCount() {
    return this._activeRequests;
  },

  _notifyLoading(delta) {
    this._activeRequests = Math.max(0, this._activeRequests + delta);
    window.dispatchEvent(new CustomEvent("smartbuy:loading", {
      detail: {
        isLoading: this._activeRequests > 0,
        activeCount: this._activeRequests
      }
    }));
  },

  buildUrl(endpoint, params = {}) {
    const baseUrl = (API_CONFIG.BASE_URL || "").replace(/\/+$/, "");
    const base = endpoint.startsWith("http://") || endpoint.startsWith("https://")
      ? endpoint
      : `${baseUrl || window.location.origin}${endpoint.startsWith("/") ? endpoint : `/${endpoint}`}`;

    const url = new URL(base);
    if (params && typeof params === "object") {
      Object.keys(params).forEach(key => {
        const val = params[key];
        if (val !== undefined && val !== null && val !== "") {
          if (Array.isArray(val)) {
            val.forEach(item => url.searchParams.append(key, String(item)));
          } else {
            url.searchParams.append(key, String(val));
          }
        }
      });
    }
    return url.toString();
  },

  /**
   * Unwraps Spring Boot ApiResponse<T> envelopes while returning direct DTOs as-is.
   */
  unwrap(payload) {
    if (
      payload &&
      typeof payload === "object" &&
      !Array.isArray(payload) &&
      Object.prototype.hasOwnProperty.call(payload, "success") &&
      Object.prototype.hasOwnProperty.call(payload, "data")
    ) {
      return payload.data;
    }
    return payload;
  },

  /**
   * Normalizes Spring Data Page<T> or raw arrays into a stable pagination structure.
   */
  normalizePage(raw) {
    const unwrapped = this.unwrap(raw);
    if (Array.isArray(unwrapped)) {
      return {
        items: unwrapped,
        content: unwrapped,
        page: 0,
        size: unwrapped.length,
        totalElements: unwrapped.length,
        totalPages: unwrapped.length > 0 ? 1 : 0,
        first: true,
        last: true
      };
    }

    if (unwrapped && Array.isArray(unwrapped.content)) {
      return {
        items: unwrapped.content,
        content: unwrapped.content,
        page: Number(unwrapped.number ?? 0),
        size: Number(unwrapped.size ?? unwrapped.content.length),
        totalElements: Number(unwrapped.totalElements ?? unwrapped.content.length),
        totalPages: Number(unwrapped.totalPages ?? 1),
        first: Boolean(unwrapped.first),
        last: Boolean(unwrapped.last)
      };
    }

    return {
      items: [],
      content: [],
      page: 0,
      size: 0,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true
    };
  },

  async _tryRefreshAccessToken() {
    if (!window.AuthService || typeof AuthService.refreshAccessToken !== "function") {
      return null;
    }
    if (!this._refreshPromise) {
      this._refreshPromise = AuthService.refreshAccessToken()
        .catch(() => null)
        .finally(() => {
          this._refreshPromise = null;
        });
    }
    return await this._refreshPromise;
  },

  async request(endpoint, options = {}) {
    const {
      method = "GET",
      params = {},
      data = null,
      headers = {},
      timeout = API_CONFIG.TIMEOUT_MS,
      signal: customSignal,
      skipAuth = false,
      rawResponse = false,
      _retried = false
    } = options;

    if (!API_CONFIG.IS_BACKEND_CONFIGURED && !endpoint.startsWith("http://") && !endpoint.startsWith("https://")) {
      const unavailableError = new ApiError(API_CONFIG.UNAVAILABLE_MESSAGE, 503, null, true);
      window.dispatchEvent(new CustomEvent("smartbuy:network-error", { detail: unavailableError }));
      throw unavailableError;
    }

    const fullUrl = this.buildUrl(endpoint, params);
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), timeout);

    if (customSignal) {
      customSignal.addEventListener("abort", () => controller.abort(), { once: true });
    }

    const requestHeaders = {
      Accept: "application/json",
      ...headers
    };

    if (!skipAuth && window.AuthService && typeof AuthService.getAccessToken === "function") {
      const token = AuthService.getAccessToken();
      if (token) {
        requestHeaders.Authorization = `Bearer ${token}`;
      }
    }

    let body = undefined;
    if (data !== null && data !== undefined && method !== "GET" && method !== "HEAD") {
      if (data instanceof FormData) {
        body = data;
      } else {
        requestHeaders["Content-Type"] = "application/json";
        body = JSON.stringify(data);
      }
    }

    this._notifyLoading(1);
    try {
      const response = await fetch(fullUrl, {
        method,
        headers: requestHeaders,
        body,
        signal: controller.signal
      });

      clearTimeout(timeoutId);

      // Handle 401 with single-flight refresh token rotation (never recurse on auth endpoints)
      const isAuthEndpoint =
        endpoint.includes("/api/auth/login") ||
        endpoint.includes("/api/auth/refresh") ||
        endpoint.includes("/api/auth/register") ||
        endpoint.includes("/api/auth/dev/");

      if (response.status === 401 && !skipAuth && !isAuthEndpoint && !_retried) {
        const refreshedToken = await this._tryRefreshAccessToken();
        if (refreshedToken) {
          return await this.request(endpoint, { ...options, _retried: true });
        }
        if (window.AuthService && typeof AuthService.clearSession === "function") {
          AuthService.clearSession(true);
        }
      }

      if (!response.ok) {
        let errorPayload = null;
        let errorMessage = `HTTP Error ${response.status}: ${response.statusText}`;

        try {
          const contentType = response.headers.get("content-type") || "";
          if (contentType.includes("application/json")) {
            errorPayload = await response.json();
            if (errorPayload) {
              if (Array.isArray(errorPayload.errors) && errorPayload.errors.length > 0) {
                errorMessage = errorPayload.errors.join("; ");
              } else if (errorPayload.message) {
                errorMessage = errorPayload.message;
              } else if (errorPayload.error) {
                errorMessage = errorPayload.error;
              }
            }
          } else {
            const rawText = await response.text();
            if (rawText) errorMessage = rawText.slice(0, 200);
          }
        } catch {
          // Keep default status error message
        }

        const apiError = new ApiError(errorMessage, response.status, errorPayload, false);

        if (apiError.isUnauthorized) {
          window.dispatchEvent(new CustomEvent("smartbuy:unauthorized", { detail: apiError }));
        } else if (apiError.isForbidden) {
          window.dispatchEvent(new CustomEvent("smartbuy:forbidden", { detail: apiError }));
        }

        throw apiError;
      }

      if (response.status === 204) {
        return null;
      }

      const contentType = response.headers.get("content-type") || "";
      if (contentType.includes("application/json")) {
        const parsed = await response.json();
        return rawResponse ? parsed : this.unwrap(parsed);
      }

      return await response.text();
    } catch (err) {
      clearTimeout(timeoutId);

      if (err instanceof ApiError) {
        throw err;
      }

      const isAbort = err && err.name === "AbortError";
      const message = isAbort
        ? `Request timed out after ${timeout}ms. Backend service might be unreachable.`
        : `Network connection failed. Unable to reach backend at ${API_CONFIG.BASE_URL}.`;

      const networkError = new ApiError(message, 0, null, true);
      window.dispatchEvent(new CustomEvent("smartbuy:network-error", { detail: networkError }));
      throw networkError;
    } finally {
      this._notifyLoading(-1);
    }
  },

  get(endpoint, params = {}, options = {}) {
    return this.request(endpoint, { ...options, method: "GET", params });
  },

  post(endpoint, data = {}, options = {}) {
    return this.request(endpoint, { ...options, method: "POST", data });
  },

  put(endpoint, data = {}, options = {}) {
    return this.request(endpoint, { ...options, method: "PUT", data });
  },

  patch(endpoint, data = {}, options = {}) {
    return this.request(endpoint, { ...options, method: "PATCH", data });
  },

  delete(endpoint, options = {}) {
    return this.request(endpoint, { ...options, method: "DELETE" });
  }
};

window.ApiError = ApiError;
window.ApiService = ApiService;
