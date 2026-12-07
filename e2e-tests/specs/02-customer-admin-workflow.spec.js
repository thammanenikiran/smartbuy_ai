const { test, expect } = require("@playwright/test");
const { setupContextWithAudit, apiJson, assertCleanAudit } = require("../helpers/test-env");

test.describe("02 - Admin Portal, Customer Portal & Complete Business Workflow", () => {
  test("Admin catalog CRUD, inventory restock, coupons, customer lifecycle, COD workflow, returns, complaints & analytics", async ({ browser }) => {
    const adminSess = await setupContextWithAudit(browser);
    const custSess = await setupContextWithAudit(browser);
    const adminPage = adminSess.page;
    const custPage = custSess.page;
    const rt = adminSess.rt;

    try {
      // -----------------------------------------------------------------------
      // A. ADMIN LOGIN -> CATEGORY (CREATE & EDIT) -> BRAND -> PRODUCTS -> RESTOCK
      // -----------------------------------------------------------------------
      await adminPage.goto(`${rt.frontendBase}/login.html`, { waitUntil: "networkidle" });
      await adminPage.fill("#login-email", rt.adminEmail);
      await adminPage.fill("#login-password", rt.adminPassword);
      await adminPage.click("#btn-login-submit");
      await adminPage.waitForURL(/admin\/dashboard\.html/, { timeout: 12000 });
      await expect(adminPage.locator(".admin-topbar")).toContainText("Bootstrap Test Admin");

      const adminToken = await adminPage.evaluate(() => JSON.parse(sessionStorage.getItem("smartbuy_auth_session")).token);

      // Categories & Brands
      await adminPage.goto(`${rt.frontendBase}/admin/categories.html`, { waitUntil: "networkidle" });
      await adminPage.click("#btn-open-add-category");
      await adminPage.fill("#cat-name", "Audio Gear");
      await adminPage.fill("#cat-desc", "Headphones and DAC hardware");
      await adminPage.click("#admin-category-form button[type='submit']");
      await expect(adminPage.locator("#admin-categories-table")).toContainText("Audio Gear");

      // Edit Category
      await adminPage.locator("#admin-categories-table .btn-edit-cat").first().click();
      await adminPage.fill("#cat-name", "Audio & ANC");
      await adminPage.click("#admin-category-form button[type='submit']");
      await expect(adminPage.locator("#admin-categories-table")).toContainText("Audio & ANC");

      // Create Brand
      await adminPage.click("#btn-open-add-brand");
      await adminPage.fill("#brand-name", "Sony");
      await adminPage.fill("#brand-desc", "Reference acoustics manufacturer");
      await adminPage.click("#admin-brand-form button[type='submit']");
      await expect(adminPage.locator("#admin-brands-table")).toContainText("Sony");

      // Products CRUD (Active 1, Active 2, Out-of-stock 3, Temp Archive/Restore 4)
      await adminPage.goto(`${rt.frontendBase}/admin/products.html`, { waitUntil: "networkidle" });

      const createProductUi = async ({ sku, name, price, discount = "0", stock, tags = "", specs = "", desc = "" }) => {
        await adminPage.click("#btn-open-add-product");
        await adminPage.fill("#prod-sku", sku);
        await adminPage.fill("#prod-name", name);
        await adminPage.selectOption("#prod-brand-id", { label: "Sony" });
        await adminPage.fill("#prod-price", price);
        await adminPage.fill("#prod-discount", discount);
        await adminPage.fill("#prod-stock", stock);
        if (tags) await adminPage.fill("#prod-tags", tags);
        if (specs) await adminPage.fill("#prod-specs", specs);
        if (desc) await adminPage.fill("#prod-desc", desc);
        await adminPage.click("#admin-product-form button[type='submit']");
        await expect(adminPage.locator("#admin-products-table")).toContainText(name);
      };

      await createProductUi({
        sku: "SB-ANC-900",
        name: "SmartBuy Studio ANC 900",
        price: "19999",
        discount: "10",
        stock: "10",
        tags: "anc,wireless,studio,headphones",
        specs: '{"Driver":"40mm","Battery":"45h","Weight":"245g"}',
        desc: "Reference active noise cancelling wireless headphones."
      });

      await createProductUi({
        sku: "SB-DAC-200",
        name: "SmartBuy Hi-Res USB DAC",
        price: "4999",
        discount: "0",
        stock: "12",
        tags: "dac,audio,usb,studio",
        specs: '{"Chip":"ESS Sabre","Output":"Balanced 4.4mm"}',
        desc: "Portable hi-res lossless USB-C DAC amplifier."
      });

      await createProductUi({
        sku: "SB-OOS-00",
        name: "SmartBuy Limited Turntable",
        price: "2999",
        discount: "0",
        stock: "0",
        tags: "turntable,vinyl,audio",
        desc: "Zero-stock item used to verify out-of-stock exclusion."
      });

      await createProductUi({
        sku: "SB-TMP-99",
        name: "SmartBuy Temp Mic",
        price: "1999",
        discount: "0",
        stock: "5",
        tags: "mic,audio",
        desc: "Temporary product for archive/restore check."
      });

      // Modify SB-DAC-200 price (4999 -> 4499) via Edit modal
      const dacRow = adminPage.locator("#admin-products-table tr", { hasText: "SmartBuy Hi-Res USB DAC" });
      await dacRow.locator(".btn-edit-prod").click();
      await adminPage.fill("#prod-price", "4499");
      await adminPage.click("#admin-product-form button[type='submit']");
      await expect(dacRow).toContainText("4,499");

      // Archive SB-TMP-99
      const tmpRow = adminPage.locator("#admin-products-table tr", { hasText: "SmartBuy Temp Mic" });
      await tmpRow.locator(".btn-archive-prod").click();
      await expect(adminPage.locator("#admin-products-table")).not.toContainText("SmartBuy Temp Mic");

      // Inventory Restock (+8 on SB-ANC-900 -> 18 units)
      await adminPage.goto(`${rt.frontendBase}/admin/inventory.html`, { waitUntil: "networkidle" });
      const invRow = adminPage.locator("#admin-inventory-table tr", { hasText: "SmartBuy Studio ANC 900" });
      await invRow.locator(".btn-adjust-stock").click();
      await adminPage.fill("#stock-delta-input", "8");
      await adminPage.fill("#stock-reason-input", "QA supplier batch restock");
      await adminPage.click("#drawer-stock-form button[type='submit']");
      await expect(invRow).toContainText("18 units");

      // Create Promotional Coupon SAVE10 via admin/payments.html UI
      await adminPage.goto(`${rt.frontendBase}/admin/payments.html`, { waitUntil: "networkidle" });
      await adminPage.click("#btn-open-add-coupon");
      await adminPage.fill("#cpn-code", "SAVE10");
      await adminPage.selectOption("#cpn-type", "PERCENTAGE");
      await adminPage.fill("#cpn-value", "10");
      await adminPage.fill("#cpn-min-order", "1000");
      await adminPage.fill("#cpn-desc", "10% QA launch coupon");
      await adminPage.click("#admin-coupon-form button[type='submit']");
      await expect(adminPage.locator("#admin-coupons-table")).toContainText("SAVE10");

      // -----------------------------------------------------------------------
      // B. CUSTOMER DIRECT REGISTRATION -> LOGIN -> PORTAL CHECKS
      // -----------------------------------------------------------------------
      await custPage.goto(`${rt.frontendBase}/register.html`, { waitUntil: "networkidle" });
      await custPage.fill("#reg-name", "Rohan Workflow");
      await custPage.fill("#reg-email", "rohan.flow@example.com");
      await custPage.fill("#reg-phone", "9876501234");
      await custPage.fill("#reg-password", "FlowPass123!");
      await custPage.fill("#reg-confirm-password", "FlowPass123!");
      await custPage.check("#reg-terms");
      await custPage.click("#btn-register-submit");
      await custPage.waitForURL(/login\.html/, { timeout: 12000 });

      await custPage.fill("#login-email", "rohan.flow@example.com");
      await custPage.fill("#login-password", "FlowPass123!");
      await custPage.click("#btn-login-submit");
      await custPage.waitForURL(/index\.html/, { timeout: 12000 });
      const custToken = await custPage.evaluate(() => JSON.parse(sessionStorage.getItem("smartbuy_auth_session")).token);

      // Profile & Address Management
      await custPage.goto(`${rt.frontendBase}/profile.html`, { waitUntil: "networkidle" });
      await custPage.fill("#edit-profile-name", "Rohan Sharma");
      await custPage.click("#edit-profile-form button[type='submit']");
      await expect(custPage.locator("#profile-header-name")).toHaveText("Rohan Sharma");

      await custPage.click('.profile-tab-btn[data-tab="addresses"]');
      await custPage.fill("#addr-recipient", "Rohan Temp Addr");
      await custPage.fill("#addr-phone", "9876501234");
      await custPage.fill("#addr-line1", "100 Church Street");
      await custPage.fill("#addr-city", "Bengaluru");
      await custPage.fill("#addr-state", "Karnataka");
      await custPage.fill("#addr-pin", "560001");
      await custPage.check("#addr-default");
      await custPage.click("#add-address-form button[type='submit']");
      await expect(custPage.locator("#profile-addresses-list")).toContainText("100 Church Street");

      // Delete address and verify removal
      await custPage.locator("#profile-addresses-list .btn-del-address").first().click();
      await expect(custPage.locator("#profile-addresses-list")).not.toContainText("100 Church Street");

      // Catalog Visibility, Search, Sort & Filter (archived item excluded!)
      await custPage.goto(`${rt.frontendBase}/products.html`, { waitUntil: "networkidle" });
      await expect(custPage.locator("#catalog-products-grid")).toContainText("SmartBuy Studio ANC 900");
      await expect(custPage.locator("#catalog-products-grid")).toContainText("4,499");
      await expect(custPage.locator("#catalog-products-grid")).not.toContainText("SmartBuy Temp Mic");

      await custPage.selectOption("#sort-select", "price_asc");
      await expect(custPage.locator("#catalog-products-grid .product-card").first()).toContainText(/Turntable|DAC/i);

      await custPage.check("#filter-in-stock");
      await expect(custPage.locator("#catalog-products-grid")).not.toContainText("SmartBuy Limited Turntable");

      await custPage.fill("#catalog-search-input", "ANC 900");
      await custPage.press("#catalog-search-input", "Enter");
      await custPage.waitForFunction(() => document.querySelectorAll("#catalog-products-grid .product-card").length === 1);
      const ancProdId = await custPage.locator("#catalog-products-grid .product-card").first().getAttribute("data-product-id");

      // Wishlist toggle -> wishlist.html -> remove
      await custPage.locator(`.btn-wishlist-toggle[data-product-id="${ancProdId}"]`).click();
      await custPage.waitForTimeout(400);
      await custPage.goto(`${rt.frontendBase}/wishlist.html`, { waitUntil: "networkidle" });
      await expect(custPage.locator("#wishlist-page-grid")).toContainText("SmartBuy Studio ANC 900");
      await custPage.locator("#wishlist-page-grid .btn-wishlist-toggle").first().click();
      await expect(custPage.locator("#wishlist-page-grid")).toContainText("Your Wishlist is Empty");

      // Product details + Add to Cart -> Cart Qty Modification -> Coupon SAVE10
      await custPage.goto(`${rt.frontendBase}/product-details.html?id=${ancProdId}`, { waitUntil: "networkidle" });
      await expect(custPage.locator("#product-details-container")).toContainText("In Stock (18 available)");
      await custPage.click("#btn-details-add");
      await custPage.waitForTimeout(500);

      await custPage.goto(`${rt.frontendBase}/cart.html`, { waitUntil: "networkidle" });
      await custPage.locator(".btn-cart-inc").first().click();
      await expect(custPage.locator(".cart-page-item-row .qty-picker-val")).toHaveText("2");
      await custPage.locator(".btn-cart-dec").first().click();
      await expect(custPage.locator(".cart-page-item-row .qty-picker-val")).toHaveText("1");

      await custPage.fill("#cart-promo-input", "SAVE10");
      await custPage.click("#btn-apply-promo");
      await expect(custPage.locator("#full-cart-container")).toContainText("Coupon (SAVE10)");

      // -----------------------------------------------------------------------
      // C. ORDER CANCELLATION CHECK (Order #1) -> Verify Stock Released
      // -----------------------------------------------------------------------
      await custPage.goto(`${rt.frontendBase}/checkout.html`, { waitUntil: "networkidle" });
      await expect(custPage.locator('input[name="payment-method"][value="ONLINE_RAZORPAY"]')).toBeDisabled();
      await custPage.fill("#ship-name", "Rohan Sharma");
      await custPage.fill("#ship-phone", "9876501234");
      await custPage.fill("#ship-address", "42 MG Road");
      await custPage.fill("#ship-city", "Bengaluru");
      await custPage.fill("#ship-state", "Karnataka");
      await custPage.fill("#ship-pincode", "560001");
      await custPage.click("#btn-place-order");
      await custPage.waitForURL(/tracking\.html\?orderId=/, { timeout: 15000 });
      const cancelOrderId = new URL(custPage.url()).searchParams.get("orderId");

      // Verify DB reserved stock (18 -> 17 available)
      const afterOrder1Prod = await apiJson(`/api/products/${ancProdId}`);
      expect(afterOrder1Prod.json.data.availableStock).toBe(17);

      // Cancel Order #1 on orders.html
      await custPage.goto(`${rt.frontendBase}/orders.html`, { waitUntil: "networkidle" });
      custPage.once("dialog", async (dialog) => {
        await dialog.accept("Ordered duplicate item by mistake");
      });
      await custPage.click(`.btn-cancel-order[data-order-id="${cancelOrderId}"]`);
      await expect(custPage.locator(`div[data-order-id="${cancelOrderId}"]`)).toContainText("CANCELLED");

      // Verify stock restored (17 -> 18)
      const afterCancelProd = await apiJson(`/api/products/${ancProdId}`);
      expect(afterCancelProd.json.data.availableStock).toBe(18);

      // -----------------------------------------------------------------------
      // D. COMPLETE BUSINESS WORKFLOW (Order #2 COD -> Shipment -> Deliver -> Complaint -> Return -> Analytics)
      // -----------------------------------------------------------------------
      await custPage.goto(`${rt.frontendBase}/product-details.html?id=${ancProdId}`, { waitUntil: "networkidle" });
      await custPage.click("#btn-details-add");
      await custPage.waitForTimeout(500);
      await custPage.goto(`${rt.frontendBase}/checkout.html`, { waitUntil: "networkidle" });
      await custPage.click("#btn-place-order"); // uses saved address automatically!
      await custPage.waitForURL(/tracking\.html\?orderId=/, { timeout: 15000 });
      const mainOrderId = new URL(custPage.url()).searchParams.get("orderId");

      // Admin receives Order #2 -> Create Shipment -> Update Order Status
      await adminPage.goto(`${rt.frontendBase}/admin/orders.html`, { waitUntil: "networkidle" });
      await adminPage.click(`.btn-manage-order[data-id="${mainOrderId}"]`);
      await expect(adminPage.locator("#drawer-create-shipment-form")).toBeVisible();
      await adminPage.click("#drawer-create-shipment-form button[type='submit']");
      await expect(adminPage.locator("#admin-general-drawer")).toContainText("SmartBuy Express");
      await adminPage.selectOption("#drawer-order-status-select", "PACKED");
      await adminPage.click("#drawer-order-status-form button[type='submit']");

      // Admin Deliveries: Update transit -> DELIVERED
      await adminPage.goto(`${rt.frontendBase}/admin/deliveries.html`, { waitUntil: "networkidle" });
      const shipRow = adminPage.locator("#admin-deliveries-table tr", { hasText: `#ORD-` }).first();
      await shipRow.locator(".btn-update-ship").click();
      await adminPage.selectOption("#ship-status-select", "IN_TRANSIT");
      await adminPage.fill("#ship-location-input", "Bengaluru Sorting Hub");
      await adminPage.click("#drawer-ship-update-form button[type='submit']");
      await expect(adminPage.locator("#admin-deliveries-table")).toContainText("IN_TRANSIT");

      // Customer tracks IN_TRANSIT
      await custPage.goto(`${rt.frontendBase}/tracking.html?orderId=${mainOrderId}`, { waitUntil: "networkidle" });
      await expect(custPage.locator("#tracking-result-container")).toContainText("SmartBuy Express");
      await expect(custPage.locator("#tracking-result-container")).toContainText("IN_TRANSIT");
      await expect(custPage.locator("#tracking-result-container")).toContainText("Bengaluru Sorting Hub");

      // Admin marks Shipment DELIVERED
      await adminPage.goto(`${rt.frontendBase}/admin/deliveries.html`, { waitUntil: "networkidle" });
      await adminPage.locator("#admin-deliveries-table .btn-update-ship").first().click();
      await adminPage.selectOption("#ship-status-select", "DELIVERED");
      await adminPage.fill("#ship-location-input", "Bengaluru Customer Doorstep");
      await adminPage.click("#drawer-ship-update-form button[type='submit']");
      await expect(adminPage.locator("#admin-deliveries-table")).toContainText("DELIVERED");

      // Customer submits Complaint -> Admin replies -> Customer sees reply
      await custPage.goto(`${rt.frontendBase}/support.html`, { waitUntil: "networkidle" });
      await custPage.fill("#comp-order-id", String(mainOrderId));
      await custPage.selectOption("#comp-category", "DEFECTIVE_PRODUCT");
      await custPage.fill("#comp-subject", "Minor cosmetic scratch on earcup");
      await custPage.fill("#comp-desc", "Small scuff mark on left aluminum housing out of the box.");
      await custPage.click("#btn-submit-complaint");
      await expect(custPage.locator("#customer-complaints-list")).toContainText("Minor cosmetic scratch on earcup");

      await adminPage.goto(`${rt.frontendBase}/admin/complaints.html`, { waitUntil: "networkidle" });
      await adminPage.locator("#admin-complaints-table .btn-manage-complaint").first().click();
      await adminPage.selectOption("#complaint-status-select", "RESOLVED");
      await adminPage.click("#drawer-complaint-status-form button[type='submit']");
      await adminPage.waitForTimeout(400);
      await adminPage.fill("#complaint-reply-input", "Verified with QA team and approved replacement credit.");
      await adminPage.click("#drawer-complaint-reply-form button[type='submit']");
      await expect(adminPage.locator("#complaint-drawer-thread")).toContainText("Verified with QA team and approved replacement credit.");

      await custPage.reload({ waitUntil: "networkidle" });
      await expect(custPage.locator("#customer-complaints-list")).toContainText("Verified with QA team and approved replacement credit.");

      // Customer Return Request on DELIVERED Order #2 -> Admin Return Approval
      await custPage.goto(`${rt.frontendBase}/orders.html`, { waitUntil: "networkidle" });
      custPage.once("dialog", async (dialog) => {
        await dialog.accept("Cosmetic scratch on earcup");
      });
      await custPage.click(`.btn-return-order[data-order-id="${mainOrderId}"]`);
      await expect(custPage.locator(`div[data-order-id="${mainOrderId}"]`)).toContainText("RETURN_REQUESTED");

      await adminPage.goto(`${rt.frontendBase}/admin/returns.html`, { waitUntil: "networkidle" });
      await adminPage.locator(`.btn-approve-return[data-id="${mainOrderId}"]`).click();
      await expect(adminPage.locator("#admin-returns-table")).toContainText("RETURNED");

      // Support Chatbot Test
      await custPage.goto(`${rt.frontendBase}/chat.html`, { waitUntil: "networkidle" });
      await custPage.fill("[data-chatbot-input]", "How do returns work for my order?");
      await custPage.click("[data-chatbot-send]");
      await custPage.waitForFunction(() => {
        const body = document.querySelector(".chat-main-body")?.innerText || "";
        return body.length > 60 && !/Typing/i.test(body);
      });

      // Admin Customer Management, Reports & Analytics Verification
      await adminPage.goto(`${rt.frontendBase}/admin/customers.html`, { waitUntil: "networkidle" });
      await expect(adminPage.locator("#admin-customers-table")).toContainText("rohan.flow@example.com");

      await adminPage.goto(`${rt.frontendBase}/admin/dashboard.html`, { waitUntil: "networkidle" });
      await expect(adminPage.locator("#admin-kpi-grid")).toContainText("Total Orders");

      await adminPage.goto(`${rt.frontendBase}/admin/reports.html`, { waitUntil: "networkidle" });
      await expect(adminPage.locator("#report-preview-container")).toContainText("Sales & Revenue Analytics");

      // Verify Admin Dashboard API reflects DB state cleanly
      const dashRes = await apiJson("/api/admin/dashboard", { token: adminToken });
      expect(dashRes.status).toBe(200);
      expect(dashRes.json.data.totalOrders).toBeGreaterThanOrEqual(2);
      expect(dashRes.json.data.totalProducts).toBeGreaterThanOrEqual(3);

      assertCleanAudit(adminSess.audit);
      assertCleanAudit(custSess.audit);
    } finally {
      await adminSess.ctx.close();
      await custSess.ctx.close();
    }
  });
});
