const { test, expect } = require("@playwright/test");
const { setupContextWithAudit, assertCleanAudit } = require("../helpers/test-env");

const VIEWPORTS = [
  { name: "desktop", width: 1280, height: 800 },
  { name: "tablet", width: 768, height: 1024 },
  { name: "mobile", width: 375, height: 812 }
];

const CUSTOMER_PAGES = [
  "index.html",
  "products.html",
  "recommendations.html",
  "compare.html",
  "wishlist.html",
  "cart.html",
  "checkout.html",
  "orders.html",
  "tracking.html",
  "profile.html",
  "support.html",
  "chat.html",
  "login.html",
  "register.html"
];

const ADMIN_PAGES = [
  "admin/dashboard.html",
  "admin/products.html",
  "admin/categories.html",
  "admin/inventory.html",
  "admin/orders.html",
  "admin/customers.html",
  "admin/deliveries.html",
  "admin/payments.html",
  "admin/returns.html",
  "admin/complaints.html",
  "admin/ai-analytics.html",
  "admin/reports.html",
  "admin/profile.html"
];

test.describe("05 - UI, Link Integrity & Cross-Device Responsive Audit", () => {
  test("All Customer & Admin pages render cleanly across Desktop, Tablet, and Mobile without overflow, broken links, or console errors", async ({ browser }) => {
    test.setTimeout(150000);
    const custSess = await setupContextWithAudit(browser);
    const adminSess = await setupContextWithAudit(browser);
    const rt = custSess.rt;

    try {
      // Sign in both sessions so protected views render real content
      await custSess.page.goto(`${rt.frontendBase}/login.html`, { waitUntil: "networkidle" });
      await custSess.page.fill("#login-email", "rohan.flow@example.com");
      await custSess.page.fill("#login-password", "FlowPass123!");
      await custSess.page.click("#btn-login-submit");
      await custSess.page.waitForURL(/index\.html/, { timeout: 12000 });

      await adminSess.page.goto(`${rt.frontendBase}/login.html`, { waitUntil: "networkidle" });
      await adminSess.page.fill("#login-email", rt.adminEmail);
      await adminSess.page.fill("#login-password", rt.adminPassword);
      await adminSess.page.click("#btn-login-submit");
      await adminSess.page.waitForURL(/admin\/dashboard\.html/, { timeout: 12000 });

      // Audit Customer pages across Desktop, Tablet, Mobile + check internal nav links on Desktop
      for (const vp of VIEWPORTS) {
        await custSess.page.setViewportSize({ width: vp.width, height: vp.height });
        for (const pg of CUSTOMER_PAGES) {
          await custSess.page.goto(`${rt.frontendBase}/${pg}`, { waitUntil: "domcontentloaded" });
          await custSess.page.waitForTimeout(350);
          const overflow = await custSess.page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
          expect(overflow, `Horizontal overflow (${overflow}px) on ${pg} at ${vp.name}`).toBeLessThanOrEqual(16);

          if (vp.name === "desktop") {
            const hrefs = await custSess.page.evaluate(() =>
              Array.from(document.querySelectorAll("a[href]"))
                .map((a) => a.getAttribute("href"))
                .filter((h) => h && !h.startsWith("#") && !h.startsWith("http") && !h.startsWith("mailto:") && !h.startsWith("tel:") && !h.startsWith("javascript:"))
            );
            for (const h of hrefs) {
              const targetUrl = new URL(h, `${rt.frontendBase}/${pg}`).toString();
              const checkRes = await custSess.page.request.get(targetUrl);
              expect(checkRes.status(), `Broken link '${h}' on ${pg}`).toBeLessThan(400);
            }
          }
        }
      }

      // Audit Admin pages across Desktop, Tablet, Mobile
      for (const vp of VIEWPORTS) {
        await adminSess.page.setViewportSize({ width: vp.width, height: vp.height });
        for (const pg of ADMIN_PAGES) {
          await adminSess.page.goto(`${rt.frontendBase}/${pg}`, { waitUntil: "domcontentloaded" });
          await adminSess.page.waitForTimeout(350);
          const overflow = await adminSess.page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
          expect(overflow, `Horizontal overflow (${overflow}px) on ${pg} at ${vp.name}`).toBeLessThanOrEqual(16);
        }
      }

      assertCleanAudit(custSess.audit);
      assertCleanAudit(adminSess.audit);
    } finally {
      await custSess.ctx.close();
      await adminSess.ctx.close();
    }
  });
});
