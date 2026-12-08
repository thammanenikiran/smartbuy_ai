/**
 * SMARTBUY AI - Enterprise Admin Operations Controller
 * Strict ROLE_ADMIN enforcement, XSS-safe DOM rendering, zero mock data,
 * and 100% alignment with Spring Boot OpenAPI /api/admin/** endpoints.
 */

const AdminDashboard = {
  _currentUser: null,
  _categoriesCache: [],
  _brandsCache: [],
  _productsCache: [],
  _ordersCache: [],
  _complaintsCache: [],
  _activeInventoryFilter: "all",
  _lastReportData: null,

  esc(val) {
    return UIState.escapeHTML(val ?? "");
  },

  safeImg(val) {
    const cleaned = UIState.safeUrl(val);
    if (cleaned) return cleaned;
    return "data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='64' height='64' viewBox='0 0 64 64'><rect width='64' height='64' fill='%23F1F5F9'/><text x='50%25' y='52%25' dominant-baseline='middle' text-anchor='middle' fill='%2394A3B8' font-family='sans-serif' font-size='10'>No Img</text></svg>";
  },

  formatINR(value) {
    return `\u20B9${Number(value || 0).toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
  },

  formatDate(value) {
    if (!value) return "—";
    try {
      const d = new Date(value);
      if (Number.isNaN(d.getTime())) return String(value);
      return d.toLocaleString("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit"
      });
    } catch {
      return String(value);
    }
  },

  statusBadge(status) {
    const s = String(status || "").toUpperCase();
    let cls = "pending";
    if (["DELIVERED", "PAID", "RESOLVED", "ACTIVE", "CONFIRMED", "APPROVED"].includes(s)) {
      cls = "delivered";
    } else if (["PROCESSING", "PACKED", "IN_PROGRESS"].includes(s)) {
      cls = "processing";
    } else if (["SHIPPED", "OUT_FOR_DELIVERY", "IN_TRANSIT", "PICKED_UP", "LABEL_CREATED"].includes(s)) {
      cls = "shipped";
    } else if (["WAITING_FOR_CUSTOMER"].includes(s)) {
      cls = "waiting";
    } else if (["OPEN", "COD_PENDING", "PENDING_PAYMENT"].includes(s)) {
      cls = "open";
    } else if (["DELIVERY_FAILED", "FAILED", "RETURN_REQUESTED", "INACTIVE"].includes(s)) {
      cls = "failed";
    } else if (["CANCELLED", "RETURNED", "CLOSED", "REFUNDED"].includes(s)) {
      cls = "cancelled";
    }
    return `<span class="status-pill ${cls}">${this.esc(s || "UNKNOWN")}</span>`;
  },

  async init() {
    this.setupGlobalListeners();
    this.checkApiHealth();

    const user = await AuthService.checkSession();
    if (!AuthService.isAuthenticated() || !AuthService.isAdmin()) {
      this.renderAccessBlocked(user);
      return;
    }

    this._currentUser = user;
    this.updateAdminTopbar(user);

    const path = window.location.pathname.toLowerCase();
    if (path.endsWith("dashboard.html") || path.endsWith("/admin/") || path.endsWith("/admin")) {
      await this.initDashboard();
    } else if (path.endsWith("products.html")) {
      await this.initProducts();
    } else if (path.endsWith("categories.html")) {
      await this.initCategories();
    } else if (path.endsWith("inventory.html")) {
      await this.initInventory();
    } else if (path.endsWith("orders.html")) {
      await this.initOrders();
    } else if (path.endsWith("customers.html")) {
      await this.initCustomers();
    } else if (path.endsWith("deliveries.html")) {
      await this.initDeliveries();
    } else if (path.endsWith("payments.html")) {
      await this.initPayments();
    } else if (path.endsWith("returns.html")) {
      await this.initReturns();
    } else if (path.endsWith("complaints.html")) {
      await this.initComplaints();
    } else if (path.endsWith("ai-analytics.html")) {
      await this.initAiAnalytics();
    } else if (path.endsWith("reports.html")) {
      await this.initReports();
    } else if (path.endsWith("profile.html")) {
      await this.initProfile();
    } else if (path.endsWith("reviews.html")) {
      this.renderUnsupportedPage("admin-reviews-table", 7, "Review Moderation Endpoint Pending", "The current Spring Boot API exposes public customer product reviews without an admin moderation endpoint.");
    } else if (path.endsWith("notifications.html")) {
      this.renderUnsupportedPage("admin-notifications-table", 6, "Broadcast Notifications Endpoint Pending", "Notification dispatch endpoints are not yet exposed by the Spring Boot API.");
    } else if (path.endsWith("settings.html")) {
      this.initSettingsNotice();
    }
  },

  renderAccessBlocked(user) {
    const main = document.querySelector(".admin-main-viewport main") || document.querySelector("main") || document.body;
    const isLoggedIn = Boolean(user && AuthService.isAuthenticated());
    const rawPath = window.location.pathname.replace(/^\/+/, "").replace(/^smartbuy_ai\//i, "");
    const redirectTarget = encodeURIComponent(rawPath || "admin/dashboard.html");
    const loginHref = `../login.html?redirect=${redirectTarget}`;

    main.innerHTML = `
      <div style="max-width: 560px; margin: 4rem auto; background: #FFFFFF; border: 1px solid #E2E8F0; border-radius: 10px; padding: 2.25rem; text-align: center; box-shadow: 0 8px 24px rgba(15,23,42,0.06);">
        <div style="width: 56px; height: 56px; margin: 0 auto 1rem; border-radius: 50%; background: #FEE2E2; color: #DC2626; display: flex; align-items: center; justify-content: center; font-size: 1.6rem;">
          <i class="bi bi-shield-lock"></i>
        </div>
        <h2 style="font-size: 1.3rem; font-weight: 700; color: #0F172A; margin-bottom: 0.6rem;">
          ${isLoggedIn ? "403 Forbidden — Administrator Access Required" : "Administrator Sign-In Required"}
        </h2>
        <p style="font-size: 0.92rem; color: #475569; line-height: 1.6; margin-bottom: 1.5rem;">
          ${isLoggedIn
            ? `Your current session (<strong>${this.esc(user.email)}</strong>, role <code>${this.esc(user.role)}</code>) does not have <code>ADMIN</code> privileges.`
            : "Please sign in with an administrator account to access SmartBuy AI operations."}
        </p>
        <div style="display: flex; gap: 0.75rem; justify-content: center; flex-wrap: wrap;">
          <a href="${loginHref}" class="btn-primary" style="padding: 0.65rem 1.25rem; text-decoration: none;">
            <i class="bi bi-box-arrow-in-right"></i> Admin Login
          </a>
          <a href="../index.html" class="btn-secondary" style="padding: 0.65rem 1.25rem; text-decoration: none;">
            Return to Storefront
          </a>
          ${isLoggedIn ? `<button id="admin-denied-logout" class="btn-secondary" style="padding: 0.65rem 1.1rem; color: #DC2626; border-color: #FECACA;">Sign Out</button>` : ""}
        </div>
      </div>
    `;

    const logoutBtn = document.getElementById("admin-denied-logout");
    if (logoutBtn) {
      logoutBtn.addEventListener("click", async () => {
        await AuthService.logout();
        window.location.href = loginHref;
      });
    }
  },

  updateAdminTopbar(user) {
    const topbarRight = document.querySelector(".admin-topbar > div:last-child");
    if (!topbarRight) return;

    const adminBadge = topbarRight.querySelector(".bi-person-circle")?.parentElement;
    if (adminBadge && user?.fullName) {
      adminBadge.innerHTML = `<i class="bi bi-person-circle"></i> ${this.esc(user.fullName)}`;
    }

    if (!document.getElementById("admin-logout-btn")) {
      const btn = document.createElement("button");
      btn.id = "admin-logout-btn";
      btn.className = "btn-secondary";
      btn.style.cssText = "font-size: 0.8rem; padding: 0.35rem 0.75rem; display: inline-flex; align-items: center; gap: 0.35rem;";
      btn.innerHTML = `<i class="bi bi-box-arrow-right"></i> Sign Out`;
      btn.addEventListener("click", async () => {
        await AuthService.logout();
        window.location.href = "../login.html";
      });
      topbarRight.appendChild(btn);
    }
  },

  setupGlobalListeners() {
    const closeBtn = document.getElementById("btn-close-general-drawer");
    const overlay = document.getElementById("admin-general-drawer-overlay");
    if (closeBtn) closeBtn.addEventListener("click", () => this.closeDrawer());
    if (overlay) overlay.addEventListener("click", () => this.closeDrawer());

    window.addEventListener("smartbuy:unauthorized", () => {
      UIState.showToast("Session expired. Please sign in as Administrator.", "error");
      this.renderAccessBlocked(null);
    });
    window.addEventListener("smartbuy:forbidden", () => {
      UIState.showToast("Administrator authorization required (403).", "error");
    });
  },

  openDrawer(title, html) {
    const drawer = document.getElementById("admin-general-drawer");
    const overlay = document.getElementById("admin-general-drawer-overlay");
    const titleEl = document.getElementById("drawer-title");
    const contentEl = document.getElementById("drawer-content");
    if (titleEl) titleEl.textContent = title;
    if (contentEl) contentEl.innerHTML = html;
    if (drawer) drawer.classList.add("active");
    if (overlay) overlay.classList.add("active");
  },

  closeDrawer() {
    const drawer = document.getElementById("admin-general-drawer");
    const overlay = document.getElementById("admin-general-drawer-overlay");
    if (drawer) drawer.classList.remove("active");
    if (overlay) overlay.classList.remove("active");
  },

  async checkApiHealth() {
    const pills = document.querySelectorAll(".backend-status-pill");
    if (!pills.length) return;
    try {
      const health = await AdminService.checkHealth();
      const online = health && (health.status === "RUNNING" || health.status === "UP");
      pills.forEach(pill => {
        pill.className = `backend-status-pill ${online ? "online" : "offline"}`;
        pill.innerHTML = `<span class="status-dot"></span><span>${online ? "Backend Online" : "Backend Degraded"}</span>`;
      });
    } catch {
      pills.forEach(pill => {
        pill.className = "backend-status-pill offline";
        pill.innerHTML = `<span class="status-dot"></span><span>Backend Offline</span>`;
      });
    }
  },

  // =========================================================================
  // 1. DASHBOARD TELEMETRY
  // =========================================================================
  async initDashboard() {
    const kpiGrid = document.getElementById("admin-kpi-grid");
    const recentTable = document.getElementById("admin-recent-orders-table");
    if (kpiGrid) {
      kpiGrid.innerHTML = `<div style="grid-column: 1 / -1; color: #64748B; font-size: 0.9rem;">Loading live metrics...</div>`;
    }

    try {
      const [summary, sales, ordersPage] = await Promise.all([
        AdminService.getDashboard(),
        AdminService.getSalesAnalytics(),
        AdminService.getAdminOrders({ page: 0, size: 8 })
      ]);

      this._ordersCache = ordersPage.content || [];

      if (kpiGrid && summary) {
        const kpis = [
          { label: "Total Revenue", val: this.formatINR(summary.totalRevenue), icon: "bi-currency-rupee", tone: "emerald" },
          { label: "Total Orders", val: Number(summary.totalOrders || 0), icon: "bi-bag-check", tone: "blue" },
          { label: "Pending Orders", val: Number(summary.pendingOrders || 0), icon: "bi-hourglass-split", tone: "amber" },
          { label: "Registered Customers", val: Number(summary.totalCustomers || 0), icon: "bi-people", tone: "purple" },
          { label: "Active Products", val: Number(summary.totalProducts || 0), icon: "bi-box-seam", tone: "blue" },
          { label: "Low Stock Alerts", val: Number(summary.lowStockCount || 0), icon: "bi-exclamation-triangle", tone: "amber" },
          { label: "Open Complaints", val: Number(summary.openComplaints || 0), icon: "bi-headset", tone: "purple" }
        ];

        kpiGrid.innerHTML = kpis.map(k => `
          <div class="admin-stat-card admin-kpi-card">
            <div class="stat-card-icon ${this.esc(k.tone)}"><i class="bi ${this.esc(k.icon)}"></i></div>
            <div>
              <div class="stat-card-label">${this.esc(k.label)}</div>
              <div class="stat-card-value">${this.esc(k.val)}</div>
            </div>
          </div>
        `).join("");
      }

      this.renderRevenueChart(sales);

      if (recentTable) {
        if (!this._ordersCache.length) {
          recentTable.innerHTML = `<tr><td colspan="6" style="text-align:center; padding: 2rem; color: #64748B;">No orders placed yet.</td></tr>`;
        } else {
          recentTable.innerHTML = this._ordersCache.map(order => `
            <tr>
              <td><strong>#${this.esc(order.orderNumber || order.id)}</strong></td>
              <td>${this.esc(order.customerName || order.customerEmail)}</td>
              <td>${this.esc(this.formatDate(order.createdAt))}</td>
              <td><strong>${this.esc(this.formatINR(order.totalAmount))}</strong></td>
              <td>${this.statusBadge(order.status)}</td>
              <td>
                <button class="btn-secondary btn-inspect-order" data-order-id="${this.esc(order.id)}" style="font-size: 0.78rem; padding: 0.3rem 0.65rem;">
                  Inspect
                </button>
              </td>
            </tr>
          `).join("");

          recentTable.querySelectorAll(".btn-inspect-order").forEach(btn => {
            btn.addEventListener("click", () => {
              const ord = this._ordersCache.find(o => String(o.id) === String(btn.dataset.orderId));
              if (ord) this.openOrderDrawer(ord);
            });
          });
        }
      }
    } catch (err) {
      if (kpiGrid) {
        kpiGrid.innerHTML = `<div style="grid-column: 1 / -1; color: #DC2626;">Failed to load dashboard metrics: ${this.esc(err.message)}</div>`;
      }
    }
  },

  renderRevenueChart(sales) {
    const canvas = document.getElementById("salesAnalyticsChart");
    if (!canvas || !sales) return;
    if (typeof Chart === "undefined") {
      const box = canvas.parentElement;
      if (box) {
        box.innerHTML = `
          <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 1rem; padding: 0.75rem;">
            <div style="padding: 1rem; background: #F8FAFC; border-radius: 6px; border: 1px solid #E2E8F0;">
              <div style="font-size: 0.78rem; color: #64748B;">Gross Revenue</div>
              <div style="font-size: 1.2rem; font-weight: 700; color: #0F172A;">${this.esc(this.formatINR(sales.totalRevenue))}</div>
            </div>
            <div style="padding: 1rem; background: #F8FAFC; border-radius: 6px; border: 1px solid #E2E8F0;">
              <div style="font-size: 0.78rem; color: #64748B;">Net Revenue</div>
              <div style="font-size: 1.2rem; font-weight: 700; color: #059669;">${this.esc(this.formatINR(sales.netRevenue))}</div>
            </div>
            <div style="padding: 1rem; background: #F8FAFC; border-radius: 6px; border: 1px solid #E2E8F0;">
              <div style="font-size: 0.78rem; color: #64748B;">Average Order Value</div>
              <div style="font-size: 1.2rem; font-weight: 700; color: #1D4ED8;">${this.esc(this.formatINR(sales.averageOrderValue))}</div>
            </div>
            <div style="padding: 1rem; background: #F8FAFC; border-radius: 6px; border: 1px solid #E2E8F0;">
              <div style="font-size: 0.78rem; color: #64748B;">Total Refunds</div>
              <div style="font-size: 1.2rem; font-weight: 700; color: #DC2626;">${this.esc(this.formatINR(sales.totalRefunds))}</div>
            </div>
          </div>
        `;
      }
      return;
    }

    new Chart(canvas.getContext("2d"), {
      type: "bar",
      data: {
        labels: ["Gross Revenue", "Net Revenue", "Avg Order Value", "Total Refunds"],
        datasets: [{
          label: "INR",
          data: [
            Number(sales.totalRevenue || 0),
            Number(sales.netRevenue || 0),
            Number(sales.averageOrderValue || 0),
            Number(sales.totalRefunds || 0)
          ],
          backgroundColor: ["#1D4ED8", "#059669", "#0284C7", "#DC2626"],
          borderRadius: 6
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: { legend: { display: false } }
      }
    });
  },

  // =========================================================================
  // 2. PRODUCT CATALOGUE MANAGEMENT
  // =========================================================================
  async initProducts() {
    await this.loadTaxonomyOptions();
    await this.loadProductsTable();

    const searchInput = document.getElementById("prod-search");
    const filterCat = document.getElementById("prod-filter-category");
    const filterBrand = document.getElementById("prod-filter-brand");
    const filterAvail = document.getElementById("prod-filter-avail");

    const triggerReload = () => this.renderFilteredProducts();
    if (searchInput) searchInput.addEventListener("input", triggerReload);
    if (filterCat) filterCat.addEventListener("change", triggerReload);
    if (filterBrand) filterBrand.addEventListener("change", triggerReload);
    if (filterAvail) filterAvail.addEventListener("change", triggerReload);

    const openBtn = document.getElementById("btn-open-add-product");
    const closeBtn = document.getElementById("btn-close-product-modal");
    const modal = document.getElementById("product-form-modal");
    const form = document.getElementById("admin-product-form");

    if (openBtn && modal) {
      openBtn.addEventListener("click", () => this.openProductModal(null));
    }
    if (closeBtn && modal) {
      closeBtn.addEventListener("click", () => modal.classList.remove("active"));
    }
    if (form) {
      form.addEventListener("submit", async (e) => {
        e.preventDefault();
        await this.handleSaveProduct();
      });
    }

    const imgFileInput = document.getElementById("prod-image-file");
    if (imgFileInput) {
      imgFileInput.addEventListener("change", async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        try {
          const uploaded = await AdminService.uploadImage(file);
          const imgField = document.getElementById("prod-image");
          if (imgField && uploaded?.url) {
            imgField.value = uploaded.url;
          }
          UIState.showToast("Image uploaded to persistent storage.", "success");
        } catch (err) {
          UIState.showToast(err.message || "Image upload failed.", "error");
        } finally {
          imgFileInput.value = "";
        }
      });
    }
  },

  async loadTaxonomyOptions() {
    try {
      const [categories, brands] = await Promise.all([
        AdminService.getCategories(),
        AdminService.getBrands()
      ]);
      this._categoriesCache = categories || [];
      this._brandsCache = brands || [];

      const filterCat = document.getElementById("prod-filter-category");
      const formCat = document.getElementById("prod-category");
      const filterBrand = document.getElementById("prod-filter-brand");
      const formBrand = document.getElementById("prod-brand-id");

      if (filterCat) {
        filterCat.innerHTML = `<option value="">All Categories</option>` +
          this._categoriesCache.map(c => `<option value="${this.esc(c.id)}">${this.esc(c.name)}</option>`).join("");
      }
      if (formCat) {
        formCat.innerHTML = `<option value="">Select category...</option>` +
          this._categoriesCache.map(c => `<option value="${this.esc(c.id)}">${this.esc(c.name)}</option>`).join("");
      }
      if (filterBrand) {
        filterBrand.innerHTML = `<option value="">All Brands</option>` +
          this._brandsCache.map(b => `<option value="${this.esc(b.id)}">${this.esc(b.name)}</option>`).join("");
      }
      if (formBrand) {
        formBrand.innerHTML = `<option value="">No Brand / Unbranded</option>` +
          this._brandsCache.map(b => `<option value="${this.esc(b.id)}">${this.esc(b.name)}</option>`).join("");
      }
    } catch (err) {
      UIState.showToast("Failed to load categories or brands.", "error");
    }
  },

  async loadProductsTable() {
    const tbody = document.getElementById("admin-products-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading products...</td></tr>`;
    try {
      const [pageRes, lowStockList] = await Promise.all([
        AdminService.getProducts({ page: 0, size: 200, sort: "newest" }),
        AdminService.getLowStockInventory(10000, 0, 200).catch(() => [])
      ]);
      const byId = new Map();
      (pageRes.content || []).forEach(p => byId.set(p.id, p));
      (lowStockList || []).forEach(p => { if (!byId.has(p.id)) byId.set(p.id, p); });
      this._productsCache = Array.from(byId.values());
      this.renderFilteredProducts();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#DC2626;">Error loading products: ${this.esc(err.message)}</td></tr>`;
    }
  },

  renderFilteredProducts() {
    const tbody = document.getElementById("admin-products-table");
    if (!tbody) return;

    const query = (document.getElementById("prod-search")?.value || "").trim().toLowerCase();
    const catId = document.getElementById("prod-filter-category")?.value || "";
    const brandId = document.getElementById("prod-filter-brand")?.value || "";
    const avail = document.getElementById("prod-filter-avail")?.value || "";

    const filtered = this._productsCache.filter(p => {
      if (query) {
        const hay = `${p.name || ""} ${p.brandName || ""} ${p.sku || ""} ${p.categoryName || ""}`.toLowerCase();
        if (!hay.includes(query)) return false;
      }
      if (catId && String(p.categoryId) !== String(catId)) return false;
      if (brandId && String(p.brandId) !== String(brandId)) return false;
      if (avail === "true" && !(p.active && p.availableStock > 0)) return false;
      if (avail === "false" && (p.active && p.availableStock > 0)) return false;
      return true;
    });

    if (!filtered.length) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No products match your filter criteria.</td></tr>`;
      return;
    }

    tbody.innerHTML = filtered.map(p => {
      const img = this.safeImg(p.primaryImageUrl || p.imageUrl);
      const isAvail = Boolean(p.active && p.availableStock > 0);
      return `
        <tr>
          <td><img src="${this.esc(img)}" alt="${this.esc(p.name)}" style="width:44px; height:44px; object-fit:cover; border-radius:4px; border:1px solid #E2E8F0;"></td>
          <td>
            <div style="font-weight: 600; color: #0F172A;">${this.esc(p.name)}</div>
            <div style="font-size: 0.76rem; color: #64748B;">SKU: ${this.esc(p.sku || "N/A")} · ${this.esc(p.brandName || "Unbranded")}</div>
          </td>
          <td>${this.esc(p.categoryName || "—")}</td>
          <td>
            <strong>${this.esc(this.formatINR(p.effectivePrice ?? p.price))}</strong>
            ${p.discountPercentage > 0 ? `<div style="font-size:0.74rem; color:#059669;">${this.esc(p.discountPercentage)}% off base ${this.esc(this.formatINR(p.price))}</div>` : ""}
          </td>
          <td><strong>${this.esc(p.availableStock ?? 0)}</strong> units</td>
          <td>
            ${!p.active
              ? `<span class="stock-badge low-stock" style="background:#FEF3C7; color:#92400E;">DRAFT / INACTIVE</span>`
              : isAvail
                ? `<span class="stock-badge in-stock">IN STOCK</span>`
                : `<span class="stock-badge low-stock">OUT OF STOCK</span>`}
          </td>
          <td style="white-space: nowrap;">
            <button class="btn-secondary btn-edit-prod" data-id="${this.esc(p.id)}" style="font-size:0.78rem; padding:0.3rem 0.6rem; margin-right:0.35rem;">Edit</button>
            ${p.active
              ? `<button class="btn-secondary btn-archive-prod" data-id="${this.esc(p.id)}" style="font-size:0.78rem; padding:0.3rem 0.6rem; color:#DC2626; border-color:#FECACA;">Archive</button>`
              : `<button class="btn-secondary btn-restore-prod" data-id="${this.esc(p.id)}" style="font-size:0.78rem; padding:0.3rem 0.6rem; color:#059669; border-color:#A7F3D0;">Approve &amp; Activate</button>`}
          </td>
        </tr>
      `;
    }).join("");

    tbody.querySelectorAll(".btn-edit-prod").forEach(btn => {
      btn.addEventListener("click", () => {
        const prod = this._productsCache.find(item => String(item.id) === String(btn.dataset.id));
        if (prod) this.openProductModal(prod);
      });
    });

    tbody.querySelectorAll(".btn-archive-prod").forEach(btn => {
      btn.addEventListener("click", async () => {
        try {
          await AdminService.archiveProduct(btn.dataset.id);
          UIState.showToast("Product archived.", "info");
          await this.loadProductsTable();
        } catch (err) {
          UIState.showToast(err.message || "Archive failed.", "error");
        }
      });
    });

    tbody.querySelectorAll(".btn-restore-prod").forEach(btn => {
      btn.addEventListener("click", async () => {
        try {
          await AdminService.restoreProduct(btn.dataset.id);
          UIState.showToast("Product restored to catalog.", "success");
          await this.loadProductsTable();
        } catch (err) {
          UIState.showToast(err.message || "Restore failed.", "error");
        }
      });
    });
  },

  openProductModal(product) {
    const modal = document.getElementById("product-form-modal");
    const titleEl = document.getElementById("product-modal-title");
    const idField = document.getElementById("prod-id-field");
    const skuField = document.getElementById("prod-sku");
    const nameField = document.getElementById("prod-name");
    const catField = document.getElementById("prod-category");
    const brandField = document.getElementById("prod-brand-id");
    const priceField = document.getElementById("prod-price");
    const discountField = document.getElementById("prod-discount");
    const stockField = document.getElementById("prod-stock");
    const availField = document.getElementById("prod-avail");
    const tagsField = document.getElementById("prod-tags");
    const imgField = document.getElementById("prod-image");
    const specsField = document.getElementById("prod-specs");
    const descField = document.getElementById("prod-desc");

    if (product) {
      if (titleEl) titleEl.textContent = `Edit Product: ${product.name}`;
      if (idField) idField.value = product.id;
      if (skuField) { skuField.value = product.sku || ""; skuField.readOnly = true; }
      if (nameField) nameField.value = product.name || "";
      if (catField) catField.value = product.categoryId ? String(product.categoryId) : "";
      if (brandField) brandField.value = product.brandId ? String(product.brandId) : "";
      if (priceField) priceField.value = product.price ?? "";
      if (discountField) discountField.value = product.discountPercentage ?? 0;
      if (stockField) {
        stockField.value = product.availableStock ?? 0;
        stockField.dataset.originalStock = String(product.availableStock ?? 0);
      }
      if (availField) availField.value = String(product.active !== false);
      if (tagsField) tagsField.value = product.tags || "";
      if (imgField) imgField.value = (product.imageUrls && product.imageUrls[0]) || product.primaryImageUrl || "";
      if (specsField) specsField.value = product.attributesJson || "";
      if (descField) descField.value = product.description || "";
    } else {
      if (titleEl) titleEl.textContent = "Add New Product";
      if (idField) idField.value = "";
      if (skuField) { skuField.value = ""; skuField.readOnly = false; }
      if (nameField) nameField.value = "";
      if (catField) catField.value = this._categoriesCache[0]?.id ? String(this._categoriesCache[0].id) : "";
      if (brandField) brandField.value = "";
      if (priceField) priceField.value = "";
      if (discountField) discountField.value = 0;
      if (stockField) { stockField.value = 25; stockField.dataset.originalStock = "25"; }
      if (availField) availField.value = "true";
      if (tagsField) tagsField.value = "";
      if (imgField) imgField.value = "";
      if (specsField) specsField.value = "";
      if (descField) descField.value = "";
    }

    if (modal) modal.classList.add("active");
  },

  async handleSaveProduct() {
    const id = document.getElementById("prod-id-field")?.value;
    const sku = (document.getElementById("prod-sku")?.value || "").trim();
    const name = (document.getElementById("prod-name")?.value || "").trim();
    const categoryId = Number(document.getElementById("prod-category")?.value);
    const brandRaw = document.getElementById("prod-brand-id")?.value;
    const brandId = brandRaw ? Number(brandRaw) : null;
    const price = Number(document.getElementById("prod-price")?.value);
    const discountPercentage = Number(document.getElementById("prod-discount")?.value || 0);
    const stockInput = document.getElementById("prod-stock");
    const stockVal = Number(stockInput?.value || 0);
    const active = document.getElementById("prod-avail")?.value !== "false";
    const tags = (document.getElementById("prod-tags")?.value || "").trim() || null;
    const imageUrl = (document.getElementById("prod-image")?.value || "").trim();
    const attributesJson = (document.getElementById("prod-specs")?.value || "").trim() || null;
    const description = (document.getElementById("prod-desc")?.value || "").trim() || null;

    if (!name || !categoryId || !price || price <= 0) {
      UIState.showToast("Please fill Name, Category, and positive Price.", "error");
      return;
    }

    try {
      if (id) {
        const updatePayload = {
          name,
          description,
          categoryId,
          brandId,
          price,
          discountPercentage,
          active,
          tags,
          attributesJson,
          imageUrls: imageUrl ? [imageUrl] : []
        };
        await AdminService.updateProduct(id, updatePayload);
        const orig = Number(stockInput?.dataset.originalStock ?? stockVal);
        const delta = stockVal - orig;
        if (!Number.isNaN(delta) && delta !== 0) {
          await AdminService.updateStock(id, delta, "Adjusted during product update");
        }
        UIState.showToast("Product updated in catalog.", "success");
      } else {
        if (!sku) {
          UIState.showToast("SKU is required for new products.", "error");
          return;
        }
        const createPayload = {
          sku,
          name,
          description,
          categoryId,
          brandId,
          price,
          discountPercentage,
          initialStock: stockVal,
          active,
          tags,
          attributesJson,
          imageUrls: imageUrl ? [imageUrl] : []
        };
        await AdminService.createProduct(createPayload);
        UIState.showToast("Product created and published.", "success");
      }

      document.getElementById("product-form-modal")?.classList.remove("active");
      await this.loadProductsTable();
    } catch (err) {
      UIState.showToast(err.message || "Failed to save product.", "error");
    }
  },

  // =========================================================================
  // 3. CATEGORIES & BRANDS MANAGEMENT
  // =========================================================================
  async initCategories() {
    await this.loadCategoriesAndBrands();

    const openCatBtn = document.getElementById("btn-open-add-category");
    const closeCatBtn = document.getElementById("btn-close-category-modal");
    const catModal = document.getElementById("category-form-modal");
    const catForm = document.getElementById("admin-category-form");

    if (openCatBtn && catModal) {
      openCatBtn.addEventListener("click", () => {
        document.getElementById("cat-id-field").value = "";
        document.getElementById("cat-name").value = "";
        document.getElementById("cat-desc").value = "";
        const titleEl = document.getElementById("category-modal-title");
        if (titleEl) titleEl.textContent = "Create New Category";
        catModal.classList.add("active");
      });
    }
    if (closeCatBtn && catModal) closeCatBtn.addEventListener("click", () => catModal.classList.remove("active"));
    if (catForm) {
      catForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const catId = document.getElementById("cat-id-field")?.value;
        const name = (document.getElementById("cat-name")?.value || "").trim();
        const description = (document.getElementById("cat-desc")?.value || "").trim() || null;
        if (!name) return;
        try {
          if (catId) {
            await AdminService.updateCategory(catId, { name, description });
            UIState.showToast("Category updated.", "success");
          } else {
            await AdminService.createCategory({ name, description });
            UIState.showToast("Category created.", "success");
          }
          catModal?.classList.remove("active");
          await this.loadCategoriesAndBrands();
        } catch (err) {
          UIState.showToast(err.message || "Category save failed.", "error");
        }
      });
    }

    const openBrandBtn = document.getElementById("btn-open-add-brand");
    const closeBrandBtn = document.getElementById("btn-close-brand-modal");
    const brandModal = document.getElementById("brand-form-modal");
    const brandForm = document.getElementById("admin-brand-form");

    if (openBrandBtn && brandModal) {
      openBrandBtn.addEventListener("click", () => {
        brandForm?.reset();
        brandModal.classList.add("active");
      });
    }
    if (closeBrandBtn && brandModal) closeBrandBtn.addEventListener("click", () => brandModal.classList.remove("active"));
    if (brandForm) {
      brandForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const name = (document.getElementById("brand-name")?.value || "").trim();
        const description = (document.getElementById("brand-desc")?.value || "").trim() || null;
        const logoUrl = (document.getElementById("brand-logo")?.value || "").trim() || null;
        if (!name) return;
        try {
          await AdminService.createBrand({ name, description, logoUrl });
          UIState.showToast("Brand created.", "success");
          brandModal?.classList.remove("active");
          await this.loadCategoriesAndBrands();
        } catch (err) {
          UIState.showToast(err.message || "Brand creation failed.", "error");
        }
      });
    }
  },

  async loadCategoriesAndBrands() {
    const catTable = document.getElementById("admin-categories-table");
    const brandTable = document.getElementById("admin-brands-table");
    try {
      const [categories, brands] = await Promise.all([
        AdminService.getCategories(),
        AdminService.getBrands()
      ]);
      this._categoriesCache = categories || [];
      this._brandsCache = brands || [];

      if (catTable) {
        if (!this._categoriesCache.length) {
          catTable.innerHTML = `<tr><td colspan="5" style="text-align:center; padding:2rem; color:#64748B;">No categories found.</td></tr>`;
        } else {
          catTable.innerHTML = this._categoriesCache.map(c => `
            <tr>
              <td>#${this.esc(c.id)}</td>
              <td>
                <div style="font-weight:600; color:#0F172A;">${this.esc(c.name)}</div>
                <div style="font-size:0.76rem; color:#64748B;">/${this.esc(c.slug)}</div>
              </td>
              <td>${this.esc(c.description || "—")}</td>
              <td>${this.statusBadge(c.active ? "ACTIVE" : "INACTIVE")}</td>
              <td>
                <button class="btn-secondary btn-edit-cat" data-id="${this.esc(c.id)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">Edit</button>
              </td>
            </tr>
          `).join("");

          catTable.querySelectorAll(".btn-edit-cat").forEach(btn => {
            btn.addEventListener("click", () => {
              const cat = this._categoriesCache.find(item => String(item.id) === String(btn.dataset.id));
              if (!cat) return;
              document.getElementById("cat-id-field").value = cat.id;
              document.getElementById("cat-name").value = cat.name || "";
              document.getElementById("cat-desc").value = cat.description || "";
              const titleEl = document.getElementById("category-modal-title");
              if (titleEl) titleEl.textContent = `Edit Category: ${cat.name}`;
              document.getElementById("category-form-modal")?.classList.add("active");
            });
          });
        }
      }

      if (brandTable) {
        if (!this._brandsCache.length) {
          brandTable.innerHTML = `<tr><td colspan="4" style="text-align:center; padding:2rem; color:#64748B;">No brands registered yet.</td></tr>`;
        } else {
          brandTable.innerHTML = this._brandsCache.map(b => `
            <tr>
              <td>#${this.esc(b.id)}</td>
              <td>
                <div style="font-weight:600; color:#0F172A;">${this.esc(b.name)}</div>
                <div style="font-size:0.76rem; color:#64748B;">/${this.esc(b.slug)}</div>
              </td>
              <td>${this.esc(b.description || "—")}</td>
              <td>${this.statusBadge(b.active ? "ACTIVE" : "INACTIVE")}</td>
            </tr>
          `).join("");
        }
      }
    } catch (err) {
      if (catTable) catTable.innerHTML = `<tr><td colspan="5" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  // =========================================================================
  // 4. INVENTORY & WAREHOUSE STOCK
  // =========================================================================
  async initInventory() {
    document.querySelectorAll(".inventory-filter-tab").forEach(tab => {
      tab.addEventListener("click", () => {
        document.querySelectorAll(".inventory-filter-tab").forEach(t => t.classList.remove("active"));
        tab.classList.add("active");
        this._activeInventoryFilter = tab.dataset.filter || "all";
        this.renderInventoryTable();
      });
    });

    await this.loadInventoryData();
  },

  async loadInventoryData() {
    const tbody = document.getElementById("admin-inventory-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading inventory...</td></tr>`;
    try {
      const [pageRes, lowStock] = await Promise.all([
        AdminService.getProducts({ page: 0, size: 100 }),
        AdminService.getLowStockInventory(10, 0, 100).catch(() => [])
      ]);
      const byId = new Map();
      (pageRes.content || []).forEach(p => byId.set(p.id, p));
      (lowStock || []).forEach(p => { if (!byId.has(p.id)) byId.set(p.id, p); });
      this._productsCache = Array.from(byId.values());
      this.renderInventoryTable();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  renderInventoryTable() {
    const tbody = document.getElementById("admin-inventory-table");
    if (!tbody) return;

    const list = this._productsCache.filter(p => {
      const qty = Number(p.availableStock ?? 0);
      if (this._activeInventoryFilter === "low") return qty > 0 && qty <= 5;
      if (this._activeInventoryFilter === "out") return qty <= 0;
      return true;
    });

    if (!list.length) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No inventory items in this view.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(p => {
      const qty = Number(p.availableStock ?? 0);
      const health = qty <= 0 ? `<span class="stock-badge out-stock">OUT OF STOCK</span>`
        : qty <= 5 ? `<span class="stock-badge low-stock">LOW STOCK</span>`
          : `<span class="stock-badge in-stock">HEALTHY</span>`;
      return `
        <tr>
          <td>#${this.esc(p.id)}</td>
          <td><strong>${this.esc(p.name)}</strong><div style="font-size:0.75rem; color:#64748B;">SKU: ${this.esc(p.sku || "N/A")}</div></td>
          <td>${this.esc(p.categoryName || "—")}</td>
          <td>${this.esc(this.formatINR(p.effectivePrice ?? p.price))}</td>
          <td><strong>${this.esc(qty)}</strong> units</td>
          <td>${health}</td>
          <td>
            <button class="btn-secondary btn-adjust-stock" data-id="${this.esc(p.id)}" style="font-size:0.78rem; padding:0.35rem 0.7rem;">
              Adjust Stock
            </button>
          </td>
        </tr>
      `;
    }).join("");

    tbody.querySelectorAll(".btn-adjust-stock").forEach(btn => {
      btn.addEventListener("click", () => {
        const prod = this._productsCache.find(item => String(item.id) === String(btn.dataset.id));
        if (!prod) return;
        this.openDrawer(`Adjust Stock: ${prod.name}`, `
          <form id="drawer-stock-form" style="display:flex; flex-direction:column; gap:1rem;">
            <div style="font-size:0.88rem; color:#475569;">Current Available Stock: <strong>${this.esc(prod.availableStock ?? 0)} units</strong></div>
            <div>
              <label style="font-size:0.82rem; font-weight:600; display:block; margin-bottom:0.3rem;">Quantity Delta (+/-) *</label>
              <input type="number" id="stock-delta-input" required value="10" style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;">
              <div style="font-size:0.75rem; color:#64748B; margin-top:0.25rem;">Positive adds units; negative subtracts units.</div>
            </div>
            <div>
              <label style="font-size:0.82rem; font-weight:600; display:block; margin-bottom:0.3rem;">Adjustment Reason *</label>
              <input type="text" id="stock-reason-input" required value="Warehouse restock" style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;">
            </div>
            <button type="submit" class="btn-primary" style="padding:0.6rem;">Apply Stock Update</button>
          </form>
        `);
        document.getElementById("drawer-stock-form")?.addEventListener("submit", async (e) => {
          e.preventDefault();
          const delta = Number(document.getElementById("stock-delta-input")?.value);
          const reason = (document.getElementById("stock-reason-input")?.value || "").trim();
          if (!reason || Number.isNaN(delta)) return;
          try {
            await AdminService.updateStock(prod.id, delta, reason);
            UIState.showToast("Inventory updated.", "success");
            this.closeDrawer();
            await this.loadInventoryData();
          } catch (err) {
            UIState.showToast(err.message || "Stock update failed.", "error");
          }
        });
      });
    });
  },

  // =========================================================================
  // 5. ORDERS MANAGEMENT
  // =========================================================================
  async initOrders() {
    await this.loadOrdersTable();
    document.getElementById("order-search")?.addEventListener("input", () => this.renderOrdersTable());
    document.getElementById("order-filter-status")?.addEventListener("change", () => this.renderOrdersTable());
  },

  async loadOrdersTable() {
    const tbody = document.getElementById("admin-all-orders-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="6" style="text-align:center; padding:2rem; color:#64748B;">Loading orders...</td></tr>`;
    try {
      const page = await AdminService.getAdminOrders({ page: 0, size: 50 });
      this._ordersCache = page.content || [];
      this.renderOrdersTable();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="6" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  renderOrdersTable() {
    const tbody = document.getElementById("admin-all-orders-table");
    if (!tbody) return;
    const query = (document.getElementById("order-search")?.value || "").trim().toLowerCase();
    const statusFilter = document.getElementById("order-filter-status")?.value || "";

    const filtered = this._ordersCache.filter(o => {
      if (query) {
        const hay = `${o.id || ""} ${o.orderNumber || ""} ${o.customerName || ""} ${o.customerEmail || ""}`.toLowerCase();
        if (!hay.includes(query)) return false;
      }
      if (statusFilter && o.status !== statusFilter) return false;
      return true;
    });

    if (!filtered.length) {
      tbody.innerHTML = `<tr><td colspan="6" style="text-align:center; padding:2rem; color:#64748B;">No orders found.</td></tr>`;
      return;
    }

    tbody.innerHTML = filtered.map(o => `
      <tr>
        <td><strong>#${this.esc(o.orderNumber || o.id)}</strong><div style="font-size:0.74rem; color:#64748B;">ID: ${this.esc(o.id)}</div></td>
        <td>
          <div style="font-weight:600;">${this.esc(o.customerName || "Customer")}</div>
          <div style="font-size:0.76rem; color:#64748B;">${this.esc(o.customerEmail || "")}</div>
        </td>
        <td>${this.esc(this.formatDate(o.createdAt))}</td>
        <td>
          <strong>${this.esc(this.formatINR(o.totalAmount))}</strong>
          <div style="font-size:0.74rem; color:#64748B;">${this.esc(o.paymentMethod || "COD")} · ${this.esc(o.paymentStatus || "")}</div>
        </td>
        <td>${this.statusBadge(o.status)}</td>
        <td>
          <button class="btn-secondary btn-manage-order" data-id="${this.esc(o.id)}" style="font-size:0.78rem; padding:0.35rem 0.7rem;">
            Manage Order
          </button>
        </td>
      </tr>
    `).join("");

    tbody.querySelectorAll(".btn-manage-order").forEach(btn => {
      btn.addEventListener("click", () => {
        const ord = this._ordersCache.find(item => String(item.id) === String(btn.dataset.id));
        if (ord) this.openOrderDrawer(ord);
      });
    });
  },

  async openOrderDrawer(order, preloadedShipment = null) {
    const statuses = [
      "CONFIRMED", "PROCESSING", "PACKED", "SHIPPED",
      "OUT_FOR_DELIVERY", "DELIVERED", "DELIVERY_FAILED",
      "CANCELLED", "RETURN_REQUESTED", "RETURNED"
    ];

    let shipment = preloadedShipment;
    if (!shipment && !["PENDING_PAYMENT", "CONFIRMED", "CANCELLED"].includes(order.status)) {
      try {
        shipment = await AdminService.getOrderTracking(order.id);
      } catch {
        shipment = null;
      }
    }

    const itemsHtml = (order.items || []).map(it => `
      <div style="display:flex; justify-content:space-between; font-size:0.84rem; padding:0.35rem 0; border-bottom:1px solid #F1F5F9;">
        <span>${this.esc(it.productName)} &times; ${this.esc(it.quantity)}</span>
        <strong>${this.esc(this.formatINR(it.totalPrice ?? (it.unitPrice * it.quantity)))}</strong>
      </div>
    `).join("");

    this.openDrawer(`Order #${order.orderNumber || order.id}`, `
      <div style="display:flex; flex-direction:column; gap:1.15rem;">
        <div style="background:#F8FAFC; padding:0.85rem; border-radius:6px; border:1px solid #E2E8F0; font-size:0.85rem;">
          <div><strong>Customer:</strong> ${this.esc(order.customerName)} (${this.esc(order.customerEmail)})</div>
          <div><strong>Payment:</strong> ${this.esc(order.paymentMethod)} (${this.esc(order.paymentStatus)})</div>
          <div><strong>Current Status:</strong> ${this.statusBadge(order.status)}</div>
          <div style="margin-top:0.35rem;"><strong>Delivery Address:</strong> ${this.esc(order.deliveryAddressSnapshot || "—")}</div>
        </div>

        <div>
          <h4 style="font-size:0.9rem; font-weight:700; margin-bottom:0.4rem;">Line Items</h4>
          ${itemsHtml || `<div style="color:#64748B; font-size:0.84rem;">No items</div>`}
          <div style="display:flex; justify-content:space-between; font-size:0.95rem; font-weight:700; margin-top:0.6rem;">
            <span>Total</span>
            <span>${this.esc(this.formatINR(order.totalAmount))}</span>
          </div>
        </div>

        <form id="drawer-order-status-form" style="display:flex; flex-direction:column; gap:0.65rem; border-top:1px solid #E2E8F0; padding-top:1rem;">
          <h4 style="font-size:0.9rem; font-weight:700;">Update Order Lifecycle Status</h4>
          <select id="drawer-order-status-select" style="padding:0.5rem; border:1px solid #CBD5E1; border-radius:4px;">
            ${statuses.map(st => `<option value="${st}" ${st === order.status ? "selected" : ""}>${st}</option>`).join("")}
          </select>
          <input type="text" id="drawer-order-comment" placeholder="Optional status transition comment" style="padding:0.5rem; border:1px solid #CBD5E1; border-radius:4px;">
          <button type="submit" class="btn-primary" style="padding:0.55rem;">Update Order Status</button>
        </form>

        <div style="border-top:1px solid #E2E8F0; padding-top:1rem;">
          <h4 style="font-size:0.9rem; font-weight:700; margin-bottom:0.5rem;">Logistics &amp; Shipment</h4>
          ${shipment ? `
            <div style="font-size:0.84rem; background:#F0FDF4; border:1px solid #BBF7D0; padding:0.75rem; border-radius:6px;">
              <div><strong>Tracking #:</strong> ${this.esc(shipment.trackingNumber)}</div>
              <div><strong>Carrier:</strong> ${this.esc(shipment.carrierName)}</div>
              <div><strong>Shipment Status:</strong> ${this.statusBadge(shipment.status)}</div>
            </div>
          ` : `
            <form id="drawer-create-shipment-form" style="display:flex; flex-direction:column; gap:0.6rem;">
              <input type="text" id="drawer-carrier-name" required value="SmartBuy Express" placeholder="Carrier Partner" style="padding:0.5rem; border:1px solid #CBD5E1; border-radius:4px;">
              <input type="number" id="drawer-est-days" required min="1" max="30" value="3" placeholder="Estimated Days" style="padding:0.5rem; border:1px solid #CBD5E1; border-radius:4px;">
              <button type="submit" class="btn-secondary" style="padding:0.55rem;">Create Shipment</button>
            </form>
          `}
        </div>
      </div>
    `);

    document.getElementById("drawer-order-status-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const newStatus = document.getElementById("drawer-order-status-select")?.value;
      const comment = document.getElementById("drawer-order-comment")?.value || "";
      try {
        await AdminService.updateOrderStatus(order.id, newStatus, comment);
        UIState.showToast(`Order #${order.orderNumber} updated to ${newStatus}.`, "success");
        this.closeDrawer();
        if (window.location.pathname.toLowerCase().endsWith("orders.html")) await this.loadOrdersTable();
        else if (window.location.pathname.toLowerCase().endsWith("dashboard.html")) await this.initDashboard();
        else if (window.location.pathname.toLowerCase().endsWith("returns.html")) await this.initReturns();
      } catch (err) {
        UIState.showToast(err.message || "Order update failed.", "error");
      }
    });

    document.getElementById("drawer-create-shipment-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const carrier = document.getElementById("drawer-carrier-name")?.value || "SmartBuy Express";
      const days = Number(document.getElementById("drawer-est-days")?.value || 3);
      try {
        const createdShipment = await AdminService.createShipment(order.id, carrier, days);
        UIState.showToast("Shipment created for order.", "success");
        const freshOrder = await AdminService.getOrderById(order.id).catch(() => ({
          ...order,
          status: order.status === "CONFIRMED" ? "PROCESSING" : order.status
        }));
        if (window.location.pathname.toLowerCase().endsWith("orders.html")) {
          await this.loadOrdersTable();
        }
        await this.openOrderDrawer(freshOrder, createdShipment);
      } catch (err) {
        UIState.showToast(err.message || "Failed to create shipment.", "error");
      }
    });
  },

  // =========================================================================
  // 6. CUSTOMERS MANAGEMENT
  // =========================================================================
  async initCustomers() {
    await this.loadCustomersTable();
    document.getElementById("customer-search")?.addEventListener("input", () => this.renderCustomersTable());
  },

  async loadCustomersTable() {
    const tbody = document.getElementById("admin-customers-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading customers...</td></tr>`;
    try {
      const page = await AdminService.getAdminCustomers({ page: 0, size: 50 });
      this._customersCache = page.content || [];
      this.renderCustomersTable();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  renderCustomersTable() {
    const tbody = document.getElementById("admin-customers-table");
    if (!tbody) return;
    const query = (document.getElementById("customer-search")?.value || "").trim().toLowerCase();
    const list = (this._customersCache || []).filter(c => {
      if (!query) return true;
      return `${c.id} ${c.fullName || ""} ${c.email || ""} ${c.phoneNumber || ""}`.toLowerCase().includes(query);
    });

    if (!list.length) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No customer accounts found.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(c => `
      <tr>
        <td>#${this.esc(c.id)}</td>
        <td><strong>${this.esc(c.fullName)}</strong></td>
        <td>${this.esc(c.email)}</td>
        <td>${this.esc(c.phoneNumber || "—")}</td>
        <td>${this.esc(this.formatDate(c.createdAt))}</td>
        <td>${this.statusBadge(c.active ? "ACTIVE" : "INACTIVE")}</td>
        <td>
          <button class="btn-secondary btn-toggle-customer" data-id="${this.esc(c.id)}" data-active="${this.esc(c.active)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">
            ${c.active ? "Deactivate" : "Activate"}
          </button>
        </td>
      </tr>
    `).join("");

    tbody.querySelectorAll(".btn-toggle-customer").forEach(btn => {
      btn.addEventListener("click", async () => {
        const nextActive = btn.dataset.active !== "true";
        try {
          await AdminService.updateCustomerStatus(btn.dataset.id, nextActive);
          UIState.showToast(`Account ${nextActive ? "activated" : "deactivated"}.`, "success");
          await this.loadCustomersTable();
        } catch (err) {
          UIState.showToast(err.message || "Status update failed.", "error");
        }
      });
    });
  },

  // =========================================================================
  // 7. DELIVERIES & SHIPMENTS
  // =========================================================================
  async initDeliveries() {
    const tbody = document.getElementById("admin-deliveries-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading shipments...</td></tr>`;

    try {
      const page = await AdminService.getAdminOrders({ page: 0, size: 40 });
      const orders = (page.content || []).filter(o => o.status !== "CANCELLED");

      const shipmentEntries = await Promise.all(
        orders.map(async (ord) => {
          if (["PENDING_PAYMENT", "CONFIRMED", "CANCELLED"].includes(ord.status)) {
            return { order: ord, shipment: null };
          }
          try {
            const ship = await AdminService.getOrderTracking(ord.id);
            return { order: ord, shipment: ship };
          } catch {
            return { order: ord, shipment: null };
          }
        })
      );

      if (!shipmentEntries.length) {
        tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No active orders or consignments found.</td></tr>`;
        return;
      }

      tbody.innerHTML = shipmentEntries.map(({ order, shipment }) => {
        if (!shipment) {
          return `
            <tr>
              <td><span style="color:#64748B;">Not Dispatched</span></td>
              <td><strong>#${this.esc(order.orderNumber || order.id)}</strong></td>
              <td>—</td>
              <td style="max-width:200px;">${this.esc(order.deliveryAddressSnapshot || "—")}</td>
              <td>—</td>
              <td>${this.statusBadge(order.status)}</td>
              <td>
                <button class="btn-primary btn-create-ship" data-order-id="${this.esc(order.id)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">
                  Create Shipment
                </button>
              </td>
            </tr>
          `;
        }
        return `
          <tr>
            <td><strong>${this.esc(shipment.trackingNumber)}</strong><div style="font-size:0.74rem; color:#64748B;">ID #${this.esc(shipment.id)}</div></td>
            <td>#${this.esc(order.orderNumber || order.id)}</td>
            <td>${this.esc(shipment.carrierName)}</td>
            <td style="max-width:200px;">${this.esc(order.deliveryAddressSnapshot || "—")}</td>
            <td>${this.esc(this.formatDate(shipment.estimatedDeliveryDate))}</td>
            <td>${this.statusBadge(shipment.status)}</td>
            <td>
              <button class="btn-secondary btn-update-ship" data-ship-id="${this.esc(shipment.id)}" data-status="${this.esc(shipment.status)}" data-tracking="${this.esc(shipment.trackingNumber)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">
                Update Tracking
              </button>
            </td>
          </tr>
        `;
      }).join("");

      tbody.querySelectorAll(".btn-create-ship").forEach(btn => {
        btn.addEventListener("click", async () => {
          try {
            await AdminService.createShipment(btn.dataset.orderId, "SmartBuy Express", 3);
            UIState.showToast("Shipment created.", "success");
            await this.initDeliveries();
          } catch (err) {
            UIState.showToast(err.message || "Failed to create shipment.", "error");
          }
        });
      });

      tbody.querySelectorAll(".btn-update-ship").forEach(btn => {
        btn.addEventListener("click", () => {
          const shipId = btn.dataset.shipId;
          const curStatus = btn.dataset.status;
          const statuses = ["LABEL_CREATED", "PICKED_UP", "IN_TRANSIT", "OUT_FOR_DELIVERY", "DELIVERED", "DELIVERY_FAILED", "RETURNED"];
          this.openDrawer(`Update Shipment ${btn.dataset.tracking}`, `
            <form id="drawer-ship-update-form" style="display:flex; flex-direction:column; gap:0.85rem;">
              <div>
                <label style="font-size:0.82rem; font-weight:600; display:block; margin-bottom:0.3rem;">Transit Status *</label>
                <select id="ship-status-select" style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;">
                  ${statuses.map(s => `<option value="${s}" ${s === curStatus ? "selected" : ""}>${s}</option>`).join("")}
                </select>
              </div>
              <div>
                <label style="font-size:0.82rem; font-weight:600; display:block; margin-bottom:0.3rem;">Hub / City Location *</label>
                <input type="text" id="ship-location-input" required value="Bengaluru Distribution Center" style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;">
              </div>
              <div>
                <label style="font-size:0.82rem; font-weight:600; display:block; margin-bottom:0.3rem;">Event Description</label>
                <input type="text" id="ship-desc-input" placeholder="Scanned at delivery hub" style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;">
              </div>
              <button type="submit" class="btn-primary" style="padding:0.6rem;">Push Tracking Update</button>
            </form>
          `);
          document.getElementById("drawer-ship-update-form")?.addEventListener("submit", async (e) => {
            e.preventDefault();
            const status = document.getElementById("ship-status-select")?.value;
            const location = (document.getElementById("ship-location-input")?.value || "").trim();
            const description = (document.getElementById("ship-desc-input")?.value || "").trim();
            try {
              await AdminService.updateShipmentStatus(shipId, status, location, description);
              UIState.showToast("Shipment status updated.", "success");
              this.closeDrawer();
              await this.initDeliveries();
            } catch (err) {
              UIState.showToast(err.message || "Tracking update failed.", "error");
            }
          });
        });
      });
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  // =========================================================================
  // 8. PAYMENTS LEDGER & PROMOTIONAL COUPONS
  // =========================================================================
  async initPayments() {
    this.setupCouponModal();
    await Promise.all([this.loadPaymentsTable(), this.loadCouponsTable()]);
  },

  async loadPaymentsTable() {
    const tbody = document.getElementById("admin-payments-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading payment records...</td></tr>`;
    try {
      const page = await AdminService.getAdminOrders({ page: 0, size: 50 });
      this._ordersCache = page.content || [];
      if (!this._ordersCache.length) {
        tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No payment transactions recorded yet.</td></tr>`;
        return;
      }
      tbody.innerHTML = this._ordersCache.map(o => `
        <tr>
          <td><code>PAY-${this.esc(o.orderNumber || o.id)}</code></td>
          <td><strong>#${this.esc(o.orderNumber || o.id)}</strong></td>
          <td>${this.esc(o.paymentMethod || "COD")}</td>
          <td><strong>${this.esc(this.formatINR(o.totalAmount))}</strong></td>
          <td>${this.statusBadge(o.paymentStatus)}</td>
          <td>${this.esc(this.formatDate(o.createdAt))}</td>
          <td>
            <button class="btn-secondary btn-inspect-pay-order" data-id="${this.esc(o.id)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">
              Inspect
            </button>
          </td>
        </tr>
      `).join("");
      tbody.querySelectorAll(".btn-inspect-pay-order").forEach(btn => {
        btn.addEventListener("click", () => {
          const ord = this._ordersCache.find(o => String(o.id) === String(btn.dataset.id));
          if (ord) this.openOrderDrawer(ord);
        });
      });
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  setupCouponModal() {
    const openBtn = document.getElementById("btn-open-add-coupon");
    const closeBtn = document.getElementById("btn-close-coupon-modal");
    const modal = document.getElementById("coupon-form-modal");
    const form = document.getElementById("admin-coupon-form");
    if (openBtn && modal) {
      openBtn.addEventListener("click", () => {
        form?.reset();
        modal.classList.add("active");
      });
    }
    if (closeBtn && modal) {
      closeBtn.addEventListener("click", () => modal.classList.remove("active"));
    }
    if (form && !form.dataset.bound) {
      form.dataset.bound = "true";
      form.addEventListener("submit", async (e) => {
        e.preventDefault();
        const code = (document.getElementById("cpn-code")?.value || "").trim().toUpperCase();
        const discountType = document.getElementById("cpn-type")?.value || "PERCENTAGE";
        const discountValue = Number(document.getElementById("cpn-value")?.value || 0);
        const minOrderAmount = Number(document.getElementById("cpn-min-order")?.value || 0);
        const description = (document.getElementById("cpn-desc")?.value || "").trim() || null;
        try {
          await AdminService.createCoupon({
            code,
            description,
            discountType,
            discountValue,
            minOrderAmount,
            validDays: 30,
            usageLimit: 1000,
            perUserLimit: 5
          });
          UIState.showToast(`Coupon ${code} created.`, "success");
          modal?.classList.remove("active");
          await this.loadCouponsTable();
        } catch (err) {
          UIState.showToast(err.message || "Coupon creation failed.", "error");
        }
      });
    }
  },

  async loadCouponsTable() {
    const tbody = document.getElementById("admin-coupons-table");
    if (!tbody) return;
    try {
      const coupons = await AdminService.getCoupons();
      if (!coupons.length) {
        tbody.innerHTML = `<tr><td colspan="6" style="text-align:center; padding:1.5rem; color:#64748B;">No promotional coupons created yet.</td></tr>`;
        return;
      }
      tbody.innerHTML = coupons.map(c => `
        <tr>
          <td><strong>${this.esc(c.code)}</strong><div style="font-size:0.75rem; color:#64748B;">${this.esc(c.description || "")}</div></td>
          <td>${c.discountType === "PERCENTAGE" ? `${this.esc(c.discountValue)}% OFF` : `${this.esc(this.formatINR(c.discountValue))} OFF`}</td>
          <td>${this.esc(this.formatINR(c.minOrderAmount || 0))}</td>
          <td>${Number(c.timesUsed || 0)} / ${Number(c.usageLimit || 0)}</td>
          <td>${this.statusBadge(c.active ? "ACTIVE" : "INACTIVE")}</td>
          <td>
            <button class="btn-secondary btn-toggle-coupon" data-id="${this.esc(c.id)}" data-active="${this.esc(c.active)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">
              ${c.active ? "Deactivate" : "Activate"}
            </button>
          </td>
        </tr>
      `).join("");

      tbody.querySelectorAll(".btn-toggle-coupon").forEach(btn => {
        btn.addEventListener("click", async () => {
          const nextActive = btn.dataset.active !== "true";
          try {
            await AdminService.updateCouponStatus(btn.dataset.id, nextActive);
            UIState.showToast(`Coupon ${nextActive ? "activated" : "deactivated"}.`, "info");
            await this.loadCouponsTable();
          } catch (err) {
            UIState.showToast(err.message || "Coupon status update failed.", "error");
          }
        });
      });
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="6" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  // =========================================================================
  // 9. RETURNS & RMA
  // =========================================================================
  async initReturns() {
    const tbody = document.getElementById("admin-returns-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">Loading return requests...</td></tr>`;
    try {
      const page = await AdminService.getAdminOrders({ page: 0, size: 100 });
      const returns = (page.content || []).filter(o => o.status === "RETURN_REQUESTED" || o.status === "RETURNED");
      this._ordersCache = returns;

      if (!returns.length) {
        tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; padding:2rem; color:#64748B;">No return requests pending or completed.</td></tr>`;
        return;
      }

      tbody.innerHTML = returns.map(o => `
        <tr>
          <td><strong>RMA-${this.esc(o.id)}</strong></td>
          <td>#${this.esc(o.orderNumber || o.id)}</td>
          <td>${this.esc(o.customerName || o.customerEmail)}</td>
          <td>${this.statusBadge(o.status)}</td>
          <td>${this.esc(this.formatINR(o.totalAmount))} (${this.esc(o.paymentStatus)})</td>
          <td>${this.esc(this.formatDate(o.updatedAt || o.createdAt))}</td>
          <td>
            ${o.status === "RETURN_REQUESTED"
              ? `<button class="btn-primary btn-approve-return" data-id="${this.esc(o.id)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">Mark Returned</button>`
              : `<button class="btn-secondary btn-view-return" data-id="${this.esc(o.id)}" style="font-size:0.78rem; padding:0.3rem 0.65rem;">Details</button>`}
          </td>
        </tr>
      `).join("");

      tbody.querySelectorAll(".btn-approve-return").forEach(btn => {
        btn.addEventListener("click", async () => {
          try {
            await AdminService.updateOrderStatus(btn.dataset.id, "RETURNED", "Return approved and processed by admin");
            UIState.showToast("Return marked as RETURNED.", "success");
            await this.initReturns();
          } catch (err) {
            UIState.showToast(err.message || "Failed to update return status.", "error");
          }
        });
      });

      tbody.querySelectorAll(".btn-view-return").forEach(btn => {
        btn.addEventListener("click", () => {
          const ord = returns.find(r => String(r.id) === String(btn.dataset.id));
          if (ord) this.openOrderDrawer(ord);
        });
      });
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  // =========================================================================
  // 10. CUSTOMER COMPLAINTS & RESPONSES
  // =========================================================================
  async initComplaints() {
    await this.loadComplaintsTable();
    document.getElementById("complaint-search")?.addEventListener("input", () => this.renderComplaintsTable());
    document.getElementById("complaint-filter-category")?.addEventListener("change", () => this.renderComplaintsTable());
    document.getElementById("complaint-filter-status")?.addEventListener("change", () => this.renderComplaintsTable());
  },

  async loadComplaintsTable() {
    const tbody = document.getElementById("admin-complaints-table");
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="8" style="text-align:center; padding:2rem; color:#64748B;">Loading complaints...</td></tr>`;
    try {
      const page = await AdminService.getComplaints({ page: 0, size: 50 });
      this._complaintsCache = page.content || [];
      this.renderComplaintsTable();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="8" style="text-align:center; color:#DC2626;">${this.esc(err.message)}</td></tr>`;
    }
  },

  renderComplaintsTable() {
    const tbody = document.getElementById("admin-complaints-table");
    if (!tbody) return;

    const query = (document.getElementById("complaint-search")?.value || "").trim().toLowerCase();
    const catFilter = document.getElementById("complaint-filter-category")?.value || "";
    const statusFilter = document.getElementById("complaint-filter-status")?.value || "";

    const list = this._complaintsCache.filter(c => {
      if (query) {
        const hay = `${c.id} ${c.referenceNumber || ""} ${c.orderNumber || ""} ${c.title || ""} ${c.customerName || ""} ${c.customerEmail || ""}`.toLowerCase();
        if (!hay.includes(query)) return false;
      }
      if (catFilter && c.category !== catFilter) return false;
      if (statusFilter && c.status !== statusFilter) return false;
      return true;
    });

    if (!list.length) {
      tbody.innerHTML = `<tr><td colspan="8" style="text-align:center; padding:2rem; color:#64748B;">No support complaints found.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(c => `
      <tr>
        <td><strong>${this.esc(c.referenceNumber || `CMP-${c.id}`)}</strong></td>
        <td>${c.orderNumber ? `#${this.esc(c.orderNumber)}` : "—"}</td>
        <td>${this.esc(c.category || "GENERAL")}</td>
        <td><strong>${this.esc(c.title)}</strong></td>
        <td>
          <div>${this.esc(c.customerName || "Shopper")}</div>
          <div style="font-size:0.74rem; color:#64748B;">${this.esc(c.customerEmail || "")}</div>
        </td>
        <td>${this.esc(this.formatDate(c.createdAt))}</td>
        <td>${this.statusBadge(c.status)}</td>
        <td>
          <button class="btn-secondary btn-manage-complaint" data-id="${this.esc(c.id)}" style="font-size:0.78rem; padding:0.35rem 0.7rem;">
            Respond
          </button>
        </td>
      </tr>
    `).join("");

    tbody.querySelectorAll(".btn-manage-complaint").forEach(btn => {
      btn.addEventListener("click", () => {
        const c = this._complaintsCache.find(item => String(item.id) === String(btn.dataset.id));
        if (c) this.openComplaintDrawer(c);
      });
    });
  },

  async openComplaintDrawer(complaint) {
    let ticket = complaint;
    try {
      ticket = await AdminService.getComplaintById(complaint.id);
    } catch {
      // Fallback to cached item
    }

    const statuses = ["OPEN", "IN_PROGRESS", "WAITING_FOR_CUSTOMER", "RESOLVED", "CLOSED"];
    const msgsHtml = (ticket.messages || []).map(m => {
      const isAdminMsg = String(m.senderRole || "").toUpperCase() === "ADMIN";
      return `
        <div style="padding:0.65rem 0.85rem; border-radius:6px; background:${isAdminMsg ? "#EFF6FF" : "#F8FAFC"}; border:1px solid ${isAdminMsg ? "#BFDBFE" : "#E2E8F0"}; margin-bottom:0.5rem;">
          <div style="display:flex; justify-content:space-between; font-size:0.75rem; color:#475569; margin-bottom:0.25rem;">
            <strong>${this.esc(m.senderRole || "USER")} · ${this.esc(m.senderEmail || "")}</strong>
            <span>${this.esc(this.formatDate(m.timestamp))}</span>
          </div>
          <div style="font-size:0.86rem; color:#0F172A;">${this.esc(m.message)}</div>
        </div>
      `;
    }).join("");

    this.openDrawer(`Ticket ${ticket.referenceNumber || `#${ticket.id}`}`, `
      <div style="display:flex; flex-direction:column; gap:1rem;">
        <div style="background:#F8FAFC; padding:0.85rem; border-radius:6px; border:1px solid #E2E8F0; font-size:0.85rem;">
          <div><strong>Subject:</strong> ${this.esc(ticket.title)}</div>
          <div><strong>Customer:</strong> ${this.esc(ticket.customerName)} (${this.esc(ticket.customerEmail)})</div>
          <div><strong>Category:</strong> ${this.esc(ticket.category)} · <strong>Status:</strong> ${this.statusBadge(ticket.status)}</div>
          <p style="margin-top:0.5rem; color:#334155; line-height:1.5;">${this.esc(ticket.description)}</p>
        </div>

        <form id="drawer-complaint-status-form" style="display:flex; gap:0.5rem; align-items:center;">
          <select id="complaint-status-select" style="flex:1; padding:0.5rem; border:1px solid #CBD5E1; border-radius:4px;">
            ${statuses.map(s => `<option value="${s}" ${s === ticket.status ? "selected" : ""}>${s}</option>`).join("")}
          </select>
          <button type="submit" class="btn-secondary" style="padding:0.5rem 0.85rem;">Save Status</button>
        </form>

        <div>
          <h4 style="font-size:0.9rem; font-weight:700; margin-bottom:0.5rem;">Conversation Thread</h4>
          <div id="complaint-drawer-thread">
            ${msgsHtml || `<div style="color:#64748B; font-size:0.84rem;">No replies posted yet.</div>`}
          </div>
        </div>

        <form id="drawer-complaint-reply-form" style="display:flex; flex-direction:column; gap:0.6rem; border-top:1px solid #E2E8F0; padding-top:0.85rem;">
          <label style="font-size:0.82rem; font-weight:600;">Post Official Admin Reply *</label>
          <textarea id="complaint-reply-input" rows="3" required placeholder="Type resolution details or follow-up message..." style="width:100%; padding:0.55rem; border:1px solid #CBD5E1; border-radius:4px;"></textarea>
          <button type="submit" class="btn-primary" style="padding:0.6rem;">Send Reply</button>
        </form>
      </div>
    `);

    document.getElementById("drawer-complaint-status-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const nextStatus = document.getElementById("complaint-status-select")?.value;
      try {
        await AdminService.updateComplaintStatus(ticket.id, nextStatus);
        UIState.showToast(`Complaint status updated to ${nextStatus}.`, "success");
        await this.loadComplaintsTable();
        await this.openComplaintDrawer(ticket);
      } catch (err) {
        UIState.showToast(err.message || "Failed to update ticket status.", "error");
      }
    });

    document.getElementById("drawer-complaint-reply-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const message = (document.getElementById("complaint-reply-input")?.value || "").trim();
      if (!message) return;
      try {
        await AdminService.replyToComplaint(ticket.id, message);
        UIState.showToast("Reply sent to customer.", "success");
        await this.loadComplaintsTable();
        await this.openComplaintDrawer(ticket);
      } catch (err) {
        UIState.showToast(err.message || "Failed to send reply.", "error");
      }
    });
  },

  // =========================================================================
  // 11. AI RECOMMENDATION ANALYTICS
  // =========================================================================
  async initAiAnalytics() {
    const kpiContainer = document.getElementById("ai-analytics-kpis");
    const mostRecEl = document.getElementById("ai-most-recommended");
    const mostClickEl = document.getElementById("ai-most-clicked");
    const offlineEl = document.getElementById("ai-offline-comparison");
    if (!kpiContainer) return;

    try {
      const [m, offline] = await Promise.all([
        AdminService.getRecommendationAnalytics(),
        AdminService.getOfflineRecommendationEvaluation().catch(() => null)
      ]);

      const cards = [
        { label: "Total Impressions", val: Number(m.totalImpressions || 0) },
        { label: "Total Clicks", val: Number(m.totalClicks || 0) },
        { label: "Click-Through Rate", val: `${Number(m.clickThroughRate || 0).toFixed(2)}%` },
        { label: "Rec-Driven Cart Adds", val: Number(m.totalCartAdditions || 0) },
        { label: "Rec-Driven Purchases", val: Number(m.totalPurchases || 0) },
        { label: "Click-to-Purchase Conv.", val: `${Number(m.conversionRate || 0).toFixed(2)}%` },
        { label: "Engaged Customers", val: `${Number(m.engagedCustomers || 0)} (${Number(m.customerEngagementRate || 0).toFixed(1)}%)` }
      ];
      kpiContainer.innerHTML = cards.map(c => `
        <div class="admin-stat-card admin-kpi-card">
          <div>
            <div class="stat-card-label">${this.esc(c.label)}</div>
            <div class="stat-card-value">${this.esc(c.val)}</div>
          </div>
        </div>
      `).join("") + (m.message ? `
        <div style="grid-column: 1 / -1; background:${m.insufficientData ? "#FEF3C7" : "#EFF6FF"}; border:1px solid ${m.insufficientData ? "#FCD34D" : "#BFDBFE"}; color:${m.insufficientData ? "#92400E" : "#1E40AF"}; padding:0.9rem 1rem; border-radius:6px; font-size:0.86rem;">
          <i class="bi bi-info-circle"></i> ${this.esc(m.message)}
        </div>
      ` : "");

      const renderProductStatTable = (items, emptyMsg, countLabel) => {
        if (!Array.isArray(items) || items.length === 0) {
          return `<div style="color:#64748B; font-size:0.86rem;">${this.esc(emptyMsg)}</div>`;
        }
        return `
          <div style="overflow-x:auto;">
            <table class="admin-table">
              <thead><tr><th>SKU</th><th>Product</th><th>${this.esc(countLabel)}</th></tr></thead>
              <tbody>
                ${items.map(it => `
                  <tr>
                    <td><code>${this.esc(it.sku || "-")}</code></td>
                    <td>${this.esc(it.name || `Product #${it.productId}`)}</td>
                    <td style="font-weight:600;">${Number(it.count || 0)}</td>
                  </tr>
                `).join("")}
              </tbody>
            </table>
          </div>
        `;
      };

      if (mostRecEl) {
        mostRecEl.innerHTML = renderProductStatTable(
          m.mostRecommendedProducts,
          "Insufficient data: no recommendation impressions recorded yet.",
          "Impressions"
        );
      }
      if (mostClickEl) {
        mostClickEl.innerHTML = renderProductStatTable(
          m.mostClickedProducts,
          "Insufficient data: no recommendation clicks recorded yet.",
          "Clicks"
        );
      }
      if (offlineEl) {
        if (!offline || !offline.sufficientData || !Array.isArray(offline.results) || offline.results.length === 0) {
          const msg = offline && offline.message
            ? offline.message
            : "Insufficient historical interaction data for offline algorithm comparison.";
          offlineEl.innerHTML = `
            <div style="background:#FEF3C7; border:1px solid #FCD34D; color:#92400E; padding:0.9rem 1rem; border-radius:6px; font-size:0.86rem;">
              <i class="bi bi-exclamation-triangle"></i> ${this.esc(msg)}
            </div>
          `;
        } else {
          offlineEl.innerHTML = `
            <div style="font-size:0.84rem; color:#475569; margin-bottom:0.75rem;">
              ${this.esc(offline.message)} Evaluated users: <strong>${Number(offline.evaluatedUsersCount || 0)}</strong>.
            </div>
            <div style="overflow-x:auto;">
              <table class="admin-table">
                <thead>
                  <tr>
                    <th>Algorithm</th>
                    <th>P@5</th>
                    <th>P@10</th>
                    <th>R@5</th>
                    <th>R@10</th>
                    <th>F1@10</th>
                    <th>NDCG@10</th>
                    <th>Hit@10</th>
                    <th>MRR</th>
                    <th>Coverage</th>
                    <th>Diversity</th>
                    <th>Latency (ms)</th>
                  </tr>
                </thead>
                <tbody>
                  ${offline.results.map(r => `
                    <tr>
                      <td style="font-weight:600;">${this.esc(r.algorithmName)}</td>
                      <td>${Number(r.precisionAt5).toFixed(4)}</td>
                      <td>${Number(r.precisionAt10).toFixed(4)}</td>
                      <td>${Number(r.recallAt5).toFixed(4)}</td>
                      <td>${Number(r.recallAt10).toFixed(4)}</td>
                      <td>${Number(r.f1At10).toFixed(4)}</td>
                      <td>${Number(r.ndcgAt10).toFixed(4)}</td>
                      <td>${Number(r.hitRateAt10).toFixed(4)}</td>
                      <td>${Number(r.mrr).toFixed(4)}</td>
                      <td>${Number(r.catalogCoverage).toFixed(4)}</td>
                      <td>${Number(r.diversity).toFixed(4)}</td>
                      <td>${Number(r.meanLatencyMs).toFixed(2)}</td>
                    </tr>
                  `).join("")}
                </tbody>
              </table>
            </div>
          `;
        }
      }
    } catch (err) {
      kpiContainer.innerHTML = `<div style="grid-column:1/-1; color:#DC2626;">Failed to load recommendation analytics: ${this.esc(err.message)}</div>`;
    }
  },

  // =========================================================================
  // 12. REPORTS & AUDIT LOGS
  // =========================================================================
  async initReports() {
    const select = document.getElementById("report-type-select");
    const exportBtn = document.getElementById("btn-export-report");

    const loadSelected = async () => {
      const type = select?.value || "sales";
      await this.renderReportDataset(type);
    };

    if (select) select.addEventListener("change", loadSelected);
    if (exportBtn) {
      exportBtn.addEventListener("click", () => this.exportCurrentReportCsv(select?.value || "sales"));
    }

    await loadSelected();
  },

  async renderReportDataset(type) {
    const container = document.getElementById("report-preview-container");
    if (!container) return;
    container.innerHTML = `<div style="color:#64748B;">Aggregating live database report...</div>`;

    try {
      let rows = [];
      let title = "Report";

      if (type === "sales") {
        title = "Sales & Revenue Analytics";
        const [sales, dash] = await Promise.all([AdminService.getSalesAnalytics(), AdminService.getDashboard()]);
        rows = [
          { Metric: "Total Revenue", Value: this.formatINR(sales.totalRevenue) },
          { Metric: "Net Revenue", Value: this.formatINR(sales.netRevenue) },
          { Metric: "Total Refunds", Value: this.formatINR(sales.totalRefunds) },
          { Metric: "Average Order Value", Value: this.formatINR(sales.averageOrderValue) },
          { Metric: "Total Orders", Value: sales.totalOrders ?? dash.totalOrders ?? 0 },
          { Metric: "Pending Orders", Value: dash.pendingOrders ?? 0 }
        ];
      } else if (type === "customers") {
        title = "Customer Accounts Analytics";
        const ca = await AdminService.getCustomerAnalytics();
        rows = [
          { Metric: "Total Customers", Value: ca.totalCustomers ?? 0 },
          { Metric: "Active Customers", Value: ca.activeCustomers ?? 0 },
          { Metric: "Inactive Customers", Value: ca.inactiveCustomers ?? 0 }
        ];
      } else if (type === "deliveries") {
        title = "Delivery & Logistics Analytics";
        const da = await AdminService.getDeliveryAnalytics();
        rows = [
          { Metric: "Total Shipments", Value: da.totalShipments ?? 0 },
          { Metric: "Delivered Shipments", Value: da.deliveredShipments ?? 0 },
          { Metric: "In-Transit Shipments", Value: da.inTransitShipments ?? 0 },
          { Metric: "Failed Shipments", Value: da.failedShipments ?? 0 },
          { Metric: "Total Return Requests", Value: da.totalReturnRequests ?? 0 }
        ];
      } else if (type === "ai") {
        title = "AI Recommendation Lift";
        const ai = await AdminService.getRecommendationAnalytics();
        rows = [
          { Metric: "Total Impressions", Value: ai.totalImpressions ?? 0 },
          { Metric: "Total Clicks", Value: ai.totalClicks ?? 0 },
          { Metric: "Click-Through Rate (%)", Value: Number(ai.clickThroughRate || 0).toFixed(2) },
          { Metric: "Total Purchases", Value: ai.totalPurchases ?? 0 },
          { Metric: "Conversion Rate (%)", Value: Number(ai.conversionRate || 0).toFixed(2) },
          { Metric: "Telemetry Note", Value: ai.message || "Sufficient telemetry collected" }
        ];
      } else if (type === "orders") {
        title = "Orders Breakdown";
        const page = await AdminService.getAdminOrders({ page: 0, size: 100 });
        rows = (page.content || []).map(o => ({
          OrderNumber: o.orderNumber,
          Customer: o.customerName,
          Status: o.status,
          Payment: `${o.paymentMethod}/${o.paymentStatus}`,
          Total: o.totalAmount
        }));
      } else if (type === "products") {
        title = "Catalog Products";
        const page = await AdminService.getProducts({ page: 0, size: 100 });
        rows = (page.content || []).map(p => ({
          ID: p.id,
          SKU: p.sku || "N/A",
          Name: p.name,
          Category: p.categoryName || "",
          Price: p.effectivePrice ?? p.price,
          Stock: p.availableStock ?? 0
        }));
      } else if (type === "inventory") {
        title = "Low Stock Warehouse Items";
        const low = await AdminService.getLowStockInventory(10, 0, 100);
        rows = low.map(p => ({
          ID: p.id,
          SKU: p.sku || "N/A",
          Name: p.name,
          AvailableStock: p.availableStock ?? 0
        }));
      }

      const auditPage = await AdminService.getAuditLogs(0, 10).catch(() => ({ content: [] }));
      this._lastReportData = rows;

      const cols = rows.length ? Object.keys(rows[0]) : ["Metric", "Value"];
      container.innerHTML = `
        <h3 style="font-size:1.05rem; font-weight:700; margin-bottom:1rem; color:#0F172A;">${this.esc(title)}</h3>
        ${!rows.length ? `<div style="color:#64748B; padding:1rem 0;">No records available for this dataset yet.</div>` : `
          <table class="admin-data-table" style="margin-bottom:2rem;">
            <thead><tr>${cols.map(c => `<th>${this.esc(c)}</th>`).join("")}</tr></thead>
            <tbody>
              ${rows.map(r => `<tr>${cols.map(c => `<td>${this.esc(r[c])}</td>`).join("")}</tr>`).join("")}
            </tbody>
          </table>
        `}
        <h4 style="font-size:0.95rem; font-weight:700; margin-bottom:0.75rem; color:#0F172A;">Recent Admin Audit Logs</h4>
        ${!(auditPage.content || []).length ? `<div style="color:#64748B; font-size:0.85rem;">No audit events logged yet.</div>` : `
          <table class="admin-data-table">
            <thead><tr><th>Time</th><th>Actor</th><th>Action</th><th>Entity</th><th>Details</th></tr></thead>
            <tbody>
              ${auditPage.content.map(a => `
                <tr>
                  <td>${this.esc(this.formatDate(a.timestamp))}</td>
                  <td>${this.esc(a.actorEmail)}</td>
                  <td><strong>${this.esc(a.action)}</strong></td>
                  <td>${this.esc(a.entityName)} #${this.esc(a.entityId)}</td>
                  <td>${this.esc(a.details || "—")}</td>
                </tr>
              `).join("")}
            </tbody>
          </table>
        `}
      `;
    } catch (err) {
      container.innerHTML = `<div style="color:#DC2626;">Failed to load report: ${this.esc(err.message)}</div>`;
    }
  },

  exportCurrentReportCsv(type) {
    const rows = this._lastReportData || [];
    if (!rows.length) {
      UIState.showToast("No report rows to export.", "info");
      return;
    }
    const cols = Object.keys(rows[0]);
    const csvSafe = (v) => {
      let s = String(v ?? "");
      if (/^[=+\-@]/.test(s)) s = `'${s}`;
      return `"${s.replace(/"/g, '""')}"`;
    };
    const lines = [
      cols.map(csvSafe).join(","),
      ...rows.map(r => cols.map(c => csvSafe(r[c])).join(","))
    ];
    const blob = new Blob([lines.join("\n")], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `smartbuy-${type}-report.csv`;
    a.click();
    URL.revokeObjectURL(url);
  },

  // =========================================================================
  // 13. ADMIN PROFILE & HONEST UNSUPPORTED PAGES
  // =========================================================================
  async initProfile() {
    try {
      const profile = await ApiService.get(API_CONFIG.ENDPOINTS.CUSTOMER.PROFILE);
      if (document.getElementById("prof-name")) document.getElementById("prof-name").value = profile.fullName || "";
      if (document.getElementById("prof-email")) document.getElementById("prof-email").value = profile.email || "";
      if (document.getElementById("prof-phone")) document.getElementById("prof-phone").value = profile.phoneNumber || "";
      if (document.getElementById("prof-role")) document.getElementById("prof-role").value = `ROLE_${profile.role || "ADMIN"}`;
    } catch (err) {
      UIState.showToast("Failed to load profile.", "error");
    }

    document.getElementById("admin-profile-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const fullName = (document.getElementById("prof-name")?.value || "").trim();
      const phoneNumber = (document.getElementById("prof-phone")?.value || "").trim();
      try {
        const updated = await ApiService.put(API_CONFIG.ENDPOINTS.CUSTOMER.PROFILE, { fullName, phoneNumber });
        this._currentUser = updated;
        this.updateAdminTopbar(updated);
        UIState.showToast("Admin profile updated.", "success");
      } catch (err) {
        UIState.showToast(err.message || "Profile update failed.", "error");
      }
    });
  },

  renderUnsupportedPage(tableBodyId, colSpan, title, description) {
    const tbody = document.getElementById(tableBodyId);
    if (tbody) {
      tbody.innerHTML = `
        <tr>
          <td colspan="${colSpan}" style="text-align:center; padding:2.5rem 1.5rem; color:#475569;">
            <i class="bi bi-info-circle text-royal-blue" style="font-size:1.5rem; display:block; margin-bottom:0.5rem;"></i>
            <strong>${this.esc(title)}</strong>
            <div style="font-size:0.85rem; color:#64748B; margin-top:0.35rem;">${this.esc(description)}</div>
          </td>
        </tr>
      `;
    }
  },

  initSettingsNotice() {
    const form = document.getElementById("admin-settings-form");
    if (form) {
      form.addEventListener("submit", (e) => {
        e.preventDefault();
        UIState.showToast("Runtime store configuration is managed via Spring Boot application properties and environment variables.", "info");
      });
    }
  }
};

document.addEventListener("DOMContentLoaded", () => {
  AdminDashboard.init();
});
window.AdminDashboard = AdminDashboard;
