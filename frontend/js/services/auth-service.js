/**
 * SMARTBUY AI - JWT Authentication & Session Service
 * Integrates strictly with Spring Security JWT endpoints (/api/auth/* & /api/customers/me).
 * Stores tab-scoped JWT session in sessionStorage (never localStorage or hardcoded secrets).
 */

const SESSION_STORAGE_KEY = "smartbuy_auth_session";

const AuthService = {
  _session: null,
  _sessionChecked: false,
  _checkSessionPromise: null,

  _loadSessionFromStorage() {
    if (this._session) return this._session;
    try {
      const raw = window.sessionStorage.getItem(SESSION_STORAGE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      if (parsed && parsed.token && parsed.user) {
        this._session = parsed;
        return parsed;
      }
    } catch {
      // Ignore corrupt session storage
    }
    return null;
  },

  _saveSession(loginResponse) {
    const expiresInMs = (Number(loginResponse.expiresIn) || 3600) * 1000;
    const session = {
      token: loginResponse.token,
      refreshToken: loginResponse.refreshToken || null,
      tokenType: loginResponse.tokenType || "Bearer",
      expiresIn: Number(loginResponse.expiresIn) || 3600,
      expiresAt: Date.now() + expiresInMs,
      user: {
        userId: loginResponse.userId,
        id: loginResponse.userId,
        fullName: loginResponse.fullName,
        email: loginResponse.email,
        role: loginResponse.role
      }
    };
    this._session = session;
    try {
      window.sessionStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
    } catch {
      // Fallback to in-memory only if storage is restricted
    }
    return session;
  },

  clearSession(expired = false) {
    this._session = null;
    this._sessionChecked = true;
    try {
      window.sessionStorage.removeItem(SESSION_STORAGE_KEY);
    } catch {
      // Ignore
    }
    if (expired) {
      window.dispatchEvent(new CustomEvent("smartbuy:session-expired"));
    }
    window.dispatchEvent(new CustomEvent("smartbuy:auth-changed", {
      detail: { isAuthenticated: false, user: null }
    }));
  },

  getAccessToken() {
    const s = this._loadSessionFromStorage();
    return s ? s.token : null;
  },

  getRefreshToken() {
    const s = this._loadSessionFromStorage();
    return s ? s.refreshToken : null;
  },

  getCurrentUser() {
    const s = this._loadSessionFromStorage();
    return s ? s.user : null;
  },

  isAuthenticated() {
    return Boolean(this.getAccessToken() && this.getCurrentUser());
  },

  isAdmin() {
    const user = this.getCurrentUser();
    return Boolean(user && String(user.role).toUpperCase() === "ADMIN");
  },

  isCustomer() {
    const user = this.getCurrentUser();
    return Boolean(user && String(user.role).toUpperCase() === "CUSTOMER");
  },

  /**
   * Verifies stored JWT against GET /api/customers/me (and refreshes if near expiry or 401).
   */
  async checkSession() {
    if (this._checkSessionPromise) {
      return await this._checkSessionPromise;
    }

    const runCheck = async () => {
      const stored = this._loadSessionFromStorage();
      if (!stored || !stored.token) {
        this._sessionChecked = true;
        window.dispatchEvent(new CustomEvent("smartbuy:auth-changed", {
          detail: { isAuthenticated: false, user: null }
        }));
        return null;
      }

      try {
        const profile = await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.PROFILE);
        if (profile && profile.email) {
          this._session.user = {
            userId: profile.id,
            id: profile.id,
            fullName: profile.fullName,
            email: profile.email,
            phoneNumber: profile.phoneNumber,
            role: profile.role,
            phoneVerified: profile.phoneVerified,
            emailVerified: profile.emailVerified,
            active: profile.active
          };
          try {
            window.sessionStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(this._session));
          } catch {
            // Ignore
          }
        }
      } catch (err) {
        if (err && (err.status === 401 || err.status === 403)) {
          this.clearSession(err.status === 401);
          return null;
        }
        // If network is temporarily offline, keep stored session until verified
      } finally {
        this._sessionChecked = true;
        window.dispatchEvent(new CustomEvent("smartbuy:auth-changed", {
          detail: { isAuthenticated: this.isAuthenticated(), user: this.getCurrentUser() }
        }));
      }
      return this.getCurrentUser();
    };

    this._checkSessionPromise = runCheck().finally(() => {
      this._checkSessionPromise = null;
    });
    return await this._checkSessionPromise;
  },

  async login(credentials) {
    if (!credentials || !credentials.email || !credentials.password) {
      throw new Error("Email and password are required.");
    }

    const payload = {
      email: credentials.email.trim(),
      password: credentials.password
    };

    const response = await ApiService.post(API_CONFIG.ENDPOINTS.AUTH.LOGIN, payload, { skipAuth: true });
    const session = this._saveSession(response);
    this._sessionChecked = true;

    window.dispatchEvent(new CustomEvent("smartbuy:auth-changed", {
      detail: { isAuthenticated: true, user: session.user }
    }));

    return response;
  },

  async refreshAccessToken() {
    const refreshToken = this.getRefreshToken();
    if (!refreshToken) {
      throw new Error("No refresh token available.");
    }

    const response = await ApiService.post(
      API_CONFIG.ENDPOINTS.AUTH.REFRESH,
      { refreshToken },
      { skipAuth: true }
    );
    const session = this._saveSession(response);
    window.dispatchEvent(new CustomEvent("smartbuy:auth-changed", {
      detail: { isAuthenticated: true, user: session.user }
    }));
    return session.token;
  },

  async register(registrationData) {
    const { fullName, email, phoneNumber, phone, password } = registrationData;
    const resolvedPhone = (phoneNumber || phone || "").trim();

    if (!fullName || !email || !resolvedPhone || !password) {
      throw new Error("Full name, email, 10-digit Indian mobile number, and password are required.");
    }

    const payload = {
      fullName: fullName.trim(),
      email: email.trim().toLowerCase(),
      phoneNumber: resolvedPhone,
      password
    };

    return await ApiService.post(API_CONFIG.ENDPOINTS.AUTH.REGISTER, payload, { skipAuth: true });
  },

  async changePassword(currentPassword, newPassword) {
    if (!currentPassword || !newPassword) {
      throw new Error("Current password and new password are required.");
    }
    return await ApiService.post(API_CONFIG.ENDPOINTS.AUTH.CHANGE_PASSWORD, {
      currentPassword,
      newPassword
    });
  },

  async logout() {
    const refreshToken = this.getRefreshToken();
    try {
      await ApiService.post(
        API_CONFIG.ENDPOINTS.AUTH.LOGOUT,
        refreshToken ? { refreshToken } : {},
        { skipAuth: true }
      );
    } catch {
      // Clear local session regardless of logout transport status
    } finally {
      this.clearSession(false);
    }
  }
};

window.AuthService = AuthService;
