/**
 * SMARTBUY AI - Customer Profile Controller
 * Connects to /api/customers/me, /api/customers/me/addresses,
 * /api/customers/me/preferences, /api/customers/me/history/search,
 * /api/auth/change-password, and /api/orders.
 */

const ProfilePage = {
  currentUser: null,

  async init() {
    if (window.AuthService && !AuthService._sessionChecked) {
      await AuthService.checkSession();
    }
    this.currentUser = AuthService.getCurrentUser();

    if (!AuthService.isAuthenticated() || !this.currentUser) {
      this.renderUnauthorizedView();
      return;
    }

    this.renderProfileDashboard();
    this.initTabs();
    await Promise.all([
      this.loadOrderHistory(),
      this.loadAddresses(),
      this.loadPreferences()
    ]);
  },

  renderUnauthorizedView() {
    const container = document.getElementById("profile-main-container");
    if (!container) return;

    UIState.renderUnauthorized(container, {
      title: "Profile Access Restricted",
      message: "Please sign in to access your customer profile, order history, addresses, and AI preferences.",
      loginUrl: "login.html?redirect=profile.html"
    });
  },

  renderProfileDashboard() {
    const user = this.currentUser;
    const nameEl = document.getElementById("profile-header-name");
    const emailEl = document.getElementById("profile-header-email");
    const roleEl = document.getElementById("profile-header-role");

    if (nameEl) nameEl.textContent = user.fullName || "Customer";
    if (emailEl) emailEl.textContent = user.email || "";
    if (roleEl) roleEl.textContent = user.role || "CUSTOMER";

    const editName = document.getElementById("edit-profile-name");
    const editEmail = document.getElementById("edit-profile-email");
    const editPhone = document.getElementById("edit-profile-phone");

    if (editName) editName.value = user.fullName || "";
    if (editEmail) editEmail.value = user.email || "";
    if (editPhone) editPhone.value = user.phoneNumber || "";

    const logoutBtn = document.getElementById("btn-profile-logout");
    if (logoutBtn) {
      logoutBtn.addEventListener("click", async () => {
        await AuthService.logout();
        window.location.href = "login.html";
      });
    }

    const editForm = document.getElementById("edit-profile-form");
    if (editForm) {
      editForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
          const updated = await CustomerService.updateProfile(
            document.getElementById("edit-profile-name").value,
            document.getElementById("edit-profile-phone").value
          );
          this.currentUser = updated;
          if (nameEl) nameEl.textContent = updated.fullName;
          await AuthService.checkSession();
          UIState.showToast("Profile updated successfully!", "success");
        } catch (err) {
          UIState.showToast(err.message || "Failed to update profile.", "error");
        }
      });
    }

    const pwForm = document.getElementById("change-password-form");
    if (pwForm) {
      pwForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const curPw = document.getElementById("cp-current").value;
        const newPw = document.getElementById("cp-new").value;
        try {
          await AuthService.changePassword(curPw, newPw);
          UIState.showToast("Password updated. Please sign in again.", "success");
          await AuthService.logout();
          setTimeout(() => { window.location.href = "login.html"; }, 1000);
        } catch (err) {
          UIState.showToast(err.message || "Password change failed.", "error");
        }
      });
    }
  },

  initTabs() {
    const tabButtons = document.querySelectorAll(".profile-tab-btn");
    const tabPanes = document.querySelectorAll(".profile-tab-pane");

    tabButtons.forEach(btn => {
      btn.addEventListener("click", () => {
        const targetTab = btn.getAttribute("data-tab");
        tabButtons.forEach(b => b.classList.remove("active"));
        tabPanes.forEach(p => p.classList.remove("active"));
        btn.classList.add("active");
        const activePane = document.getElementById(`tab-pane-${targetTab}`);
        if (activePane) activePane.classList.add("active");
      });
    });

    if (window.location.hash) {
      const tabName = window.location.hash.replace("#", "");
      const matchBtn = document.querySelector(`.profile-tab-btn[data-tab="${tabName}"]`);
      if (matchBtn) matchBtn.click();
    }
  },

  async loadOrderHistory() {
    const container = document.getElementById("profile-orders-list");
    if (!container) return;

    container.innerHTML = `<div style="padding: 2rem; text-align: center; color: #64748B;"><i class="bi bi-arrow-clockwise spin-icon"></i> Loading orders...</div>`;

    try {
      const pageData = await OrderService.getOrders({ page: 0, size: 10 });
      const orders = pageData.items || [];

      if (orders.length === 0) {
        container.innerHTML = `
          <div style="text-align: center; padding: 3rem 1rem; color: #94A3B8;">
            <i class="bi bi-receipt-cutoff" style="font-size: 2.5rem; color: #CBD5E1; margin-bottom: 0.75rem; display: block;"></i>
            <h4 style="font-size: 1.1rem; font-weight: 700; color: #101B36; margin-bottom: 0.35rem;">No Order History Found</h4>
            <p style="font-size: 0.88rem; max-width: 400px; margin: 0 auto 1.5rem;">You haven't placed any orders yet.</p>
            <a href="products.html" class="btn-primary" style="padding: 0.5rem 1.25rem; font-size: 0.85rem;">Browse Products</a>
          </div>
        `;
        return;
      }

      container.innerHTML = orders.map(order => `
        <div style="background: #F8FAFC; border: 1px solid #E2E8F0; border-radius: var(--radius-md); padding: 1.25rem; margin-bottom: 1rem;">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.75rem; border-bottom: 1px solid #E2E8F0; padding-bottom: 0.75rem; flex-wrap: wrap; gap: 0.5rem;">
            <div>
              <span style="font-weight: 700; color: #101B36;">${UIState.escapeHTML(order.orderNumber || `#${order.id}`)}</span>
              <span style="font-size: 0.8rem; color: #64748B; margin-left: 0.75rem;">${order.createdAt ? new Date(order.createdAt).toLocaleDateString() : ""}</span>
            </div>
            <div style="display: flex; align-items: center; gap: 0.75rem;">
              <span style="font-size: 0.78rem; font-weight: 700; padding: 0.2rem 0.6rem; border-radius: 999px; background: #ECFDF5; color: #059669;">
                ${UIState.escapeHTML(order.status)}
              </span>
              <a href="tracking.html?orderId=${encodeURIComponent(order.id)}" class="btn-hero-secondary" style="font-size: 0.8rem; padding: 0.35rem 0.85rem;">
                <i class="bi bi-truck"></i> Track
              </a>
            </div>
          </div>
          <div style="display: flex; justify-content: space-between; align-items: center; font-size: 0.9rem;">
            <div style="color: #64748B;">${(order.items || []).length} item(s) • ${UIState.escapeHTML(order.paymentMethod)} (${UIState.escapeHTML(order.paymentStatus)})</div>
            <div style="font-weight: 800; color: #101B36; font-family: 'Outfit';">Total: ${UIState.formatINR(order.totalAmount)}</div>
          </div>
        </div>
      `).join("");
    } catch (err) {
      container.innerHTML = `<div style="padding: 2rem; text-align: center; color: #EF4444;">Unable to load orders (${UIState.escapeHTML(err.message)}).</div>`;
    }
  },

  async loadAddresses() {
    const listEl = document.getElementById("profile-addresses-list");
    const form = document.getElementById("add-address-form");
    if (!listEl) return;

    const render = async () => {
      try {
        const addresses = await CustomerService.getAddresses();
        if (addresses.length === 0) {
          listEl.innerHTML = `<p style="color:#64748B; font-size:0.9rem;">No saved addresses yet. Add your delivery address below.</p>`;
        } else {
          listEl.innerHTML = addresses.map(a => `
            <div style="background:#F8FAFC; border:1px solid #E2E8F0; border-radius:8px; padding:1rem; margin-bottom:0.75rem; display:flex; justify-content:space-between; align-items:flex-start; gap:1rem;">
              <div style="font-size:0.88rem; color:#334155;">
                <div style="font-weight:700; color:#0F172A;">
                  ${UIState.escapeHTML(a.recipientName)} (${UIState.escapeHTML(a.addressType)})
                  ${a.isDefault ? '<span style="font-size:0.72rem; background:#DBEAFE; color:#1D4ED8; padding:0.1rem 0.45rem; border-radius:999px; margin-left:0.4rem;">Default</span>' : ""}
                </div>
                <div>${UIState.escapeHTML(a.addressLine1)}${a.addressLine2 ? `, ${UIState.escapeHTML(a.addressLine2)}` : ""}</div>
                <div>${UIState.escapeHTML(a.city)}, ${UIState.escapeHTML(a.state)} - ${UIState.escapeHTML(a.postalCode)}</div>
                <div style="color:#64748B;">Phone: ${UIState.escapeHTML(a.phoneNumber)}</div>
              </div>
              <button type="button" class="btn-secondary btn-del-address" data-id="${UIState.escapeHTML(a.id)}" style="color:#DC2626; padding:0.3rem 0.6rem; font-size:0.8rem;">
                <i class="bi bi-trash"></i>
              </button>
            </div>
          `).join("");

          listEl.querySelectorAll(".btn-del-address").forEach(btn => {
            btn.addEventListener("click", async () => {
              try {
                await CustomerService.deleteAddress(btn.getAttribute("data-id"));
                UIState.showToast("Address deleted", "info");
                render();
              } catch (err) {
                UIState.showToast(err.message || "Failed to delete address", "error");
              }
            });
          });
        }
      } catch (err) {
        listEl.innerHTML = `<p style="color:#EF4444;">Failed to load addresses: ${UIState.escapeHTML(err.message)}</p>`;
      }
    };

    if (form && !form.dataset.bound) {
      form.dataset.bound = "true";
      form.addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
          await CustomerService.createAddress({
            recipientName: document.getElementById("addr-recipient").value.trim(),
            phoneNumber: document.getElementById("addr-phone").value.trim(),
            addressLine1: document.getElementById("addr-line1").value.trim(),
            city: document.getElementById("addr-city").value.trim(),
            state: document.getElementById("addr-state").value.trim(),
            postalCode: document.getElementById("addr-pin").value.trim(),
            country: "India",
            addressType: document.getElementById("addr-type").value || "HOME",
            default: document.getElementById("addr-default").checked
          });
          form.reset();
          UIState.showToast("Delivery address added!", "success");
          render();
        } catch (err) {
          UIState.showToast(err.message || "Could not save address", "error");
        }
      });
    }

    await render();
  },

  async loadPreferences() {
    const form = document.getElementById("preferences-form");
    const searchesEl = document.getElementById("recent-searches-list");
    if (!form) return;

    try {
      const [pref, searches] = await Promise.all([
        CustomerService.getPreferences(),
        CustomerService.getSearchHistory(10)
      ]);
      if (pref) {
        document.getElementById("pref-categories").value = pref.preferredCategories || "";
        document.getElementById("pref-brands").value = pref.preferredBrands || "";
        document.getElementById("pref-email-notif").checked = Boolean(pref.emailNotifications);
        document.getElementById("pref-sms-notif").checked = Boolean(pref.smsNotifications);
        document.getElementById("pref-promo-notif").checked = Boolean(pref.promotionalNotifications);
      }
      if (searchesEl) {
        searchesEl.innerHTML = searches && searches.length > 0
          ? searches.map(q => `<span class="pref-chip" style="background:#F1F5F9;color:#334155;border-color:#CBD5E1;">${UIState.escapeHTML(q)}</span>`).join("")
          : `<span style="color:#94A3B8; font-size:0.85rem;">No recorded searches yet.</span>`;
      }
    } catch {
      // Ignore if unavailable
    }

    if (!form.dataset.bound) {
      form.dataset.bound = "true";
      form.addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
          await CustomerService.updatePreferences({
            preferredCategories: document.getElementById("pref-categories").value.trim(),
            preferredBrands: document.getElementById("pref-brands").value.trim(),
            emailNotifications: document.getElementById("pref-email-notif").checked,
            smsNotifications: document.getElementById("pref-sms-notif").checked,
            promotionalNotifications: document.getElementById("pref-promo-notif").checked
          });
          UIState.showToast("Preferences saved! Recommendations will adapt on next load.", "success");
        } catch (err) {
          UIState.showToast(err.message || "Failed to update preferences", "error");
        }
      });
    }
  }
};

window.ProfilePage = ProfilePage;
