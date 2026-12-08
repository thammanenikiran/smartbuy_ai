/**
 * SMARTBUY AI - Authentication Controller
 * Integrates Login and Customer Registration
 * strictly matching Spring Boot DTO validation rules.
 */

const AuthPage = {
  init() {
    this.initPasswordToggles();
    this.initLoginForm();
    this.initRegisterForm();
    this.initStrengthMeter();
    if (window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED) {
      const alertBox = document.getElementById("auth-alert");
      if (alertBox) {
        this.showAlert(alertBox, "error", API_CONFIG.UNAVAILABLE_MESSAGE);
      }
    }
  },

  initPasswordToggles() {
    document.querySelectorAll(".btn-toggle-password").forEach(btn => {
      btn.addEventListener("click", () => {
        const targetId = btn.getAttribute("data-target");
        const input = document.getElementById(targetId);
        if (!input) return;

        const isPassword = input.type === "password";
        input.type = isPassword ? "text" : "password";

        const icon = btn.querySelector("i");
        if (icon) {
          icon.className = isPassword ? "bi bi-eye-slash-fill" : "bi bi-eye-fill";
        }
      });
    });
  },

  _safeRedirectUrl(rawRedirect, role) {
    const defaultTarget = String(role || "").toUpperCase() === "ADMIN" ? "admin/dashboard.html" : "index.html";
    if (!rawRedirect || typeof rawRedirect !== "string") return defaultTarget;
    const trimmed = rawRedirect.trim().replace(/^\/+/, "").replace(/^smartbuy_ai\//i, "");
    // Prevent open redirect: allow only relative .html pages within the same site
    if (/^[a-zA-Z0-9_\-/]+\.html(\?.*)?$/.test(trimmed) && !trimmed.startsWith("//")) {
      return trimmed;
    }
    return defaultTarget;
  },

  initLoginForm() {
    const form = document.getElementById("login-form");
    if (!form) return;

    form.addEventListener("submit", async (e) => {
      e.preventDefault();

      const emailInput = document.getElementById("login-email");
      const passwordInput = document.getElementById("login-password");
      const submitBtn = document.getElementById("btn-login-submit");
      const alertBox = document.getElementById("auth-alert");

      this.clearAlert(alertBox);

      const email = emailInput.value.trim();
      const password = passwordInput.value;

      let isValid = true;
      if (!this.validateEmail(email)) {
        this.setFieldError("login-email", "Please enter a valid email address.");
        isValid = false;
      } else {
        this.clearFieldError("login-email");
      }

      if (!password) {
        this.setFieldError("login-password", "Please enter your password.");
        isValid = false;
      } else {
        this.clearFieldError("login-password");
      }

      if (!isValid) return;

      submitBtn.disabled = true;
      const originalText = submitBtn.innerHTML;
      submitBtn.innerHTML = '<i class="bi bi-arrow-clockwise spin-icon"></i> Authenticating...';

      try {
        const res = await AuthService.login({ email, password });

        this.showAlert(alertBox, "success", "Login successful! Redirecting...");
        const params = new URLSearchParams(window.location.search);
        const redirectTarget = this._safeRedirectUrl(params.get("redirect"), res.role);
        setTimeout(() => {
          window.location.href = redirectTarget;
        }, 500);
      } catch (err) {
        submitBtn.disabled = false;
        submitBtn.innerHTML = originalText;

        if (err.isNetworkError || err.isServiceUnavailable) {
          const offlineMsg = (window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED)
            ? API_CONFIG.UNAVAILABLE_MESSAGE
            : "Cannot connect to authentication service. Ensure the SmartBuy AI backend is running.";
          this.showAlert(alertBox, "error", offlineMsg);
        } else if (err.status === 403) {
          this.showAlert(
            alertBox,
            "error",
            "Account is not activated yet. Complete account verification or contact support."
          );
        } else if (err.status === 401) {
          this.showAlert(alertBox, "error", "Invalid email or password.");
        } else if (err.status === 429) {
          this.showAlert(alertBox, "error", err.message || "Too many login attempts. Please wait and try again.");
        } else {
          this.showAlert(alertBox, "error", err.message || "Authentication failed.");
        }
      }
    });
  },

  initRegisterForm() {
    const form = document.getElementById("register-form");
    if (!form) return;

    form.addEventListener("submit", async (e) => {
      e.preventDefault();

      const nameInput = document.getElementById("reg-name");
      const emailInput = document.getElementById("reg-email");
      const phoneInput = document.getElementById("reg-phone");
      const passwordInput = document.getElementById("reg-password");
      const confirmInput = document.getElementById("reg-confirm-password");
      const termsInput = document.getElementById("reg-terms");
      const submitBtn = document.getElementById("btn-register-submit");
      const alertBox = document.getElementById("auth-alert");

      this.clearAlert(alertBox);

      let isValid = true;
      const name = nameInput.value.trim();
      if (name.length < 2 || name.length > 100) {
        this.setFieldError("reg-name", "Full name must be between 2 and 100 characters.");
        isValid = false;
      } else {
        this.clearFieldError("reg-name");
      }

      const email = emailInput.value.trim();
      if (!this.validateEmail(email)) {
        this.setFieldError("reg-email", "Please provide a valid email address.");
        isValid = false;
      } else {
        this.clearFieldError("reg-email");
      }

      const phone = phoneInput.value.trim();
      if (!/^[6-9][0-9]{9}$/.test(phone)) {
        this.setFieldError("reg-phone", "Enter a valid 10-digit Indian mobile number (starts with 6-9).");
        isValid = false;
      } else {
        this.clearFieldError("reg-phone");
      }

      const password = passwordInput.value;
      if (password.length < 8 || password.length > 72) {
        this.setFieldError("reg-password", "Password must contain 8 to 72 characters.");
        isValid = false;
      } else {
        this.clearFieldError("reg-password");
      }

      const confirm = confirmInput.value;
      if (password !== confirm) {
        this.setFieldError("reg-confirm-password", "Passwords do not match.");
        isValid = false;
      } else {
        this.clearFieldError("reg-confirm-password");
      }

      if (termsInput && !termsInput.checked) {
        this.showAlert(alertBox, "error", "You must agree to the Terms of Service and Privacy Policy.");
        return;
      }

      if (!isValid) return;

      submitBtn.disabled = true;
      const originalText = submitBtn.innerHTML;
      submitBtn.innerHTML = '<i class="bi bi-arrow-clockwise spin-icon"></i> Creating Account...';

      try {
        const res = await AuthService.register({
          fullName: name,
          email,
          phoneNumber: phone,
          password
        });

        submitBtn.disabled = false;
        submitBtn.innerHTML = originalText;

        const canDirectLogin = res && res.active !== false;
        this.showAlert(
          alertBox,
          "success",
          canDirectLogin
            ? `${res.message || "Registration successful."} Redirecting to login...`
            : `${res.message || "Registration successful."} Account verification is required before signing in.`
        );

        if (canDirectLogin) {
          setTimeout(() => {
            window.location.href = `login.html?registered=true&email=${encodeURIComponent(email)}`;
          }, 700);
        }
      } catch (err) {
        submitBtn.disabled = false;
        submitBtn.innerHTML = originalText;

        if (err.isNetworkError || err.isServiceUnavailable) {
          const offlineMsg = (window.API_CONFIG && !API_CONFIG.IS_BACKEND_CONFIGURED)
            ? API_CONFIG.UNAVAILABLE_MESSAGE
            : "Backend service offline. Ensure the SmartBuy AI backend is running.";
          this.showAlert(alertBox, "error", offlineMsg);
        } else if (err.status === 409) {
          this.showAlert(alertBox, "error", err.message || "Email or phone number is already registered.");
        } else {
          this.showAlert(alertBox, "error", err.message || "Registration failed. Please check your details.");
        }
      }
    });
  },

  initStrengthMeter() {
    const passwordInput = document.getElementById("reg-password");
    const meterFill = document.getElementById("strength-meter-fill");
    const meterLabel = document.getElementById("strength-text");

    if (!passwordInput || !meterFill) return;

    passwordInput.addEventListener("input", (e) => {
      const val = e.target.value;
      let score = 0;
      if (val.length >= 8) score++;
      if (/[A-Z]/.test(val)) score++;
      if (/[0-9]/.test(val)) score++;
      if (/[^A-Za-z0-9]/.test(val)) score++;

      let width = "0%";
      let color = "#E2E8F0";
      let text = "Too weak";

      switch (score) {
        case 1:
          width = "25%"; color = "#EF4444"; text = "Weak (add letters/numbers)"; break;
        case 2:
          width = "50%"; color = "#F59E0B"; text = "Medium"; break;
        case 3:
          width = "75%"; color = "#3B82F6"; text = "Good"; break;
        case 4:
          width = "100%"; color = "#10B981"; text = "Strong"; break;
        default:
          width = val.length > 0 ? "15%" : "0%"; color = "#EF4444"; text = "Too weak";
      }

      meterFill.style.width = width;
      meterFill.style.backgroundColor = color;
      if (meterLabel) meterLabel.textContent = text;
    });
  },

  validateEmail(email) {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
  },

  setFieldError(fieldId, message) {
    const field = document.getElementById(fieldId);
    const errorEl = document.getElementById(`${fieldId}-error`);
    if (field) field.classList.add("is-invalid");
    if (errorEl) {
      errorEl.textContent = message;
      errorEl.classList.add("active");
    }
  },

  clearFieldError(fieldId) {
    const field = document.getElementById(fieldId);
    const errorEl = document.getElementById(`${fieldId}-error`);
    if (field) field.classList.remove("is-invalid");
    if (errorEl) {
      errorEl.textContent = "";
      errorEl.classList.remove("active");
    }
  },

  showAlert(alertBox, type, message) {
    if (!alertBox) return;
    alertBox.className = `auth-alert-box active ${type}`;
    const icon = document.createElement("i");
    icon.className = `bi ${type === "success" ? "bi-check-circle-fill" : "bi-exclamation-triangle-fill"}`;
    const msgDiv = document.createElement("div");
    msgDiv.textContent = String(message || "");
    alertBox.innerHTML = "";
    alertBox.appendChild(icon);
    alertBox.appendChild(msgDiv);
  },

  clearAlert(alertBox) {
    if (!alertBox) return;
    alertBox.className = "auth-alert-box";
    alertBox.innerHTML = "";
  }
};

window.AuthPage = AuthPage;
