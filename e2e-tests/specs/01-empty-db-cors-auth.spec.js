const { test, expect } = require("@playwright/test");
const { getRuntime, setupContextWithAudit, apiJson, assertCleanAudit } = require("../helpers/test-env");

test.describe("01 - CORS, Empty DB Behavior, Form Validation, Auth & Session Lifecycle", () => {
  test("CORS allows configured frontend origin and rejects untrusted origin", async () => {
    const rt = getRuntime();
    const allowedRes = await fetch(`${rt.apiBase}/api/products`, {
      method: "OPTIONS",
      headers: {
        Origin: rt.frontendBase,
        "Access-Control-Request-Method": "GET"
      }
    });
    expect(allowedRes.status).toBe(200);
    expect(allowedRes.headers.get("access-control-allow-origin")).toBe(rt.frontendBase);

    const evilRes = await fetch(`${rt.apiBase}/api/products`, {
      method: "OPTIONS",
      headers: {
        Origin: "https://untrusted-evil-site.example",
        "Access-Control-Request-Method": "GET"
      }
    });
    expect(evilRes.headers.get("access-control-allow-origin")).toBeNull();
  });

  test("Empty database renders honest empty states with zero mock data", async ({ browser }) => {
    const { ctx, page, audit, rt } = await setupContextWithAudit(browser);
    try {
      await page.goto(`${rt.frontendBase}/products.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#catalog-products-grid")).toContainText(/No Products Found/i);

      await page.goto(`${rt.frontendBase}/recommendations.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#trending-ai-picks-grid")).toContainText(/No|Unavailable|Empty/i);

      await page.goto(`${rt.frontendBase}/index.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#categories-grid")).toContainText(/No categories available yet/i);
      await expect(page.locator("#ai-recommendations-grid")).toContainText(/No recommendations available yet|No Recommendations|popular/i);

      assertCleanAudit(audit);
    } finally {
      await ctx.close();
    }
  });

  test("Customer registration validation, direct dev activation, login, logout & session refresh/expiration", async ({ browser }) => {
    const { ctx, page, audit, rt } = await setupContextWithAudit(browser);
    try {
      // 1. Form validation checks on register.html and verify dev activation UI is removed
      await page.goto(`${rt.frontendBase}/register.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#dev-activation-panel")).toHaveCount(0);
      await expect(page.locator("#dev-activate-key")).toHaveCount(0);
      await expect(page.locator("#btn-dev-activate-submit")).toHaveCount(0);

      await page.fill("#reg-name", "A");
      await page.fill("#reg-email", "not-an-email");
      await page.fill("#reg-phone", "12345");
      await page.fill("#reg-password", "short");
      await page.fill("#reg-confirm-password", "mismatch");
      await page.check("#reg-terms");
      await page.click("#btn-register-submit");
      await expect(page.locator("body")).toContainText(/valid email|between 2 and 100|10-digit Indian mobile/i);

      // 2. Valid Registration -> Redirects to login.html -> Immediate Login (verification flags remain false)
      await page.fill("#reg-name", "Aarav QA");
      await page.fill("#reg-email", "aarav.qa@example.com");
      await page.fill("#reg-phone", "9876543210");
      await page.fill("#reg-password", "CustomerPass123!");
      await page.fill("#reg-confirm-password", "CustomerPass123!");
      await page.click("#btn-register-submit");

      await expect(page.locator("#auth-alert")).toContainText(/Registration successful/i);
      await page.waitForURL(/login\.html/, { timeout: 12000 });
      await expect(page.locator("#dev-activation-panel")).toHaveCount(0);
      await expect(page.locator("#login-email")).toHaveValue("aarav.qa@example.com");

      await page.fill("#login-password", "CustomerPass123!");
      await page.click("#btn-login-submit");
      await page.waitForURL(/index\.html/, { timeout: 12000 });
      await expect(page.locator("#nav-auth-container")).toContainText("Aarav");

      // Verify phoneVerified and emailVerified stayed false in DB while account is active
      const token = await page.evaluate(() => JSON.parse(sessionStorage.getItem("smartbuy_auth_session")).token);
      const profileRes = await apiJson("/api/customers/me", { token });
      expect(profileRes.status).toBe(200);
      expect(profileRes.json.data.active).toBe(true);
      expect(profileRes.json.data.phoneVerified).toBe(false);
      expect(profileRes.json.data.emailVerified).toBe(false);

      // Verify legacy dev activation endpoint is disabled
      const legacyActivateRes = await apiJson("/api/auth/dev/activate", {
        method: "POST",
        body: { email: "aarav.qa@example.com", activationKey: "any" }
      });
      expect(legacyActivateRes.status).toBe(401);

      // 3. Logout via profile.html
      await page.goto(`${rt.frontendBase}/profile.html`, { waitUntil: "domcontentloaded" });
      await page.click("#btn-profile-logout");
      await page.waitForURL(/login\.html/, { timeout: 12000 });
      const cleared = await page.evaluate(() => sessionStorage.getItem("smartbuy_auth_session"));
      expect(cleared).toBeNull();

      // 4. Refresh token rotation & expired session recovery test
      await page.fill("#login-email", "aarav.qa@example.com");
      await page.fill("#login-password", "CustomerPass123!");
      await page.click("#btn-login-submit");
      await page.waitForURL(/index\.html/, { timeout: 12000 });

      // Corrupt access token while keeping valid refreshToken -> ApiService must auto-refresh seamlessly
      audit.allowExpectedStatus = true;
      await page.evaluate(() => {
        const s = JSON.parse(sessionStorage.getItem("smartbuy_auth_session"));
        s.token = "invalid.expired.token";
        sessionStorage.setItem("smartbuy_auth_session", JSON.stringify(s));
      });
      await page.goto(`${rt.frontendBase}/profile.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#profile-header-email")).toHaveText("aarav.qa@example.com");

      // Corrupt BOTH tokens -> session must expire cleanly and render unauthorized card
      await page.evaluate(() => {
        const s = JSON.parse(sessionStorage.getItem("smartbuy_auth_session"));
        s.token = "bad.token.value";
        s.refreshToken = "bad-refresh-token";
        sessionStorage.setItem("smartbuy_auth_session", JSON.stringify(s));
      });
      await page.goto(`${rt.frontendBase}/profile.html`, { waitUntil: "domcontentloaded" });
      await expect(page.locator("#profile-main-container")).toContainText(/Profile Access Restricted|Sign In/i);
      const afterExpired = await page.evaluate(() => sessionStorage.getItem("smartbuy_auth_session"));
      expect(afterExpired).toBeNull();
    } finally {
      await ctx.close();
    }
  });
});
