const { test, expect } = require("@playwright/test");
const { getRuntime, setupContextWithAudit, apiJson, assertCleanAudit } = require("../helpers/test-env");

async function registerAndLoginCustomer(rt, fullName, email, phone, password) {
  await apiJson("/api/auth/register", {
    method: "POST",
    body: { fullName, email, phoneNumber: phone, password }
  });
  const login = await apiJson("/api/auth/login", {
    method: "POST",
    body: { email, password }
  });
  return login.json.token;
}

test.describe("03 - AI Recommendation Engine Verification", () => {
  test("Cold-start, browsing/purchase history, content & collaborative filtering, similarity, OOS exclusion & metrics", async ({ browser }) => {
    const rt = getRuntime();
    const adminLogin = await apiJson("/api/auth/login", {
      method: "POST",
      body: { email: rt.adminEmail, password: rt.adminPassword }
    });
    const adminToken = adminLogin.json.token;

    // Fetch existing catalog products & verify out-of-stock exclusion
    const catalogRes = await apiJson("/api/products?page=0&size=20");
    const products = catalogRes.json.data.content;
    const ancProd = products.find((p) => p.sku === "SB-ANC-900");
    const dacProd = products.find((p) => p.sku === "SB-DAC-200");
    const oosProd = products.find((p) => p.sku === "SB-OOS-00");
    expect(ancProd).toBeTruthy();
    expect(dacProd).toBeTruthy();
    expect(oosProd).toBeTruthy();

    // 1. Cold-Start Customer with Preference Categories
    const coldToken = await registerAndLoginCustomer(
      rt,
      "Cold Start User",
      "coldstart.ai@example.com",
      "9876511111",
      "ColdPass123!"
    );
    await apiJson("/api/customers/me/preferences", {
      method: "PUT",
      token: coldToken,
      body: {
        preferredCategories: "Audio & ANC",
        preferredBrands: "Sony",
        emailNotifications: true,
        smsNotifications: false,
        promotionalNotifications: true
      }
    });

    const coldRecs = await apiJson("/api/recommendations/personalized?limit=10", { token: coldToken });
    expect(coldRecs.status).toBe(200);
    const coldList = coldRecs.json.data;
    expect(coldList.length).toBeGreaterThan(0);
    expect(coldList.some((r) => r.productId === oosProd.id)).toBe(false);

    // 2. Collaborative + Content-Based + Browsing & Purchase History
    const peerToken = await registerAndLoginCustomer(
      rt,
      "Peer Buyer",
      "peer.ai@example.com",
      "9876522222",
      "PeerPass123!"
    );
    // Peer interacts with both ANC Headphones & USB DAC
    await apiJson("/api/interactions", {
      method: "POST",
      token: peerToken,
      body: { productId: ancProd.id, interactionType: "PURCHASE", context: "ai_test" }
    });
    await apiJson("/api/interactions", {
      method: "POST",
      token: peerToken,
      body: { productId: dacProd.id, interactionType: "PURCHASE", context: "ai_test" }
    });

    // Target user views ANC Headphones -> Hybrid ranking should surface USB DAC & exclude OOS + self
    const targetToken = await registerAndLoginCustomer(
      rt,
      "Target Shopper",
      "target.ai@example.com",
      "9876533333",
      "TargetPass123!"
    );
    await apiJson("/api/interactions", {
      method: "POST",
      token: targetToken,
      body: { productId: ancProd.id, interactionType: "VIEW", context: "product_details" }
    });

    const targetRecs = await apiJson("/api/recommendations/personalized?limit=10", { token: targetToken });
    expect(targetRecs.status).toBe(200);
    const targetList = targetRecs.json.data;
    expect(targetList.some((r) => r.productId === dacProd.id)).toBe(true);
    expect(targetList.some((r) => r.productId === oosProd.id)).toBe(false);
    expect(targetList.some((r) => r.productId === ancProd.id)).toBe(false);

    // 3. Product Similarity & Frequently Bought Together (OOS excluded)
    const simRes = await apiJson(`/api/recommendations/similar/${ancProd.id}?limit=10`);
    expect(simRes.status).toBe(200);
    expect(simRes.json.data.some((r) => r.productId === oosProd.id)).toBe(false);

    const fbtRes = await apiJson(`/api/recommendations/frequently-bought-together/${ancProd.id}?limit=10`);
    expect(fbtRes.status).toBe(200);
    expect(fbtRes.json.data.some((r) => r.productId === dacProd.id)).toBe(true);
    expect(fbtRes.json.data.some((r) => r.productId === oosProd.id)).toBe(false);

    // 4. Record real recommendation feedback (IMPRESSION + CLICK) & verify UI display
    await apiJson("/api/recommendations/feedback", {
      method: "POST",
      token: targetToken,
      body: { productId: dacProd.id, recommendationType: "HYBRID", action: "IMPRESSION" }
    });
    await apiJson("/api/recommendations/feedback", {
      method: "POST",
      token: targetToken,
      body: { productId: dacProd.id, recommendationType: "HYBRID", action: "CLICK" }
    });

    const { ctx, page, audit } = await setupContextWithAudit(browser);
    try {
      await page.goto(`${rt.frontendBase}/login.html`, { waitUntil: "networkidle" });
      await page.fill("#login-email", "target.ai@example.com");
      await page.fill("#login-password", "TargetPass123!");
      await page.click("#btn-login-submit");
      await page.waitForURL(/index\.html/, { timeout: 12000 });

      await page.goto(`${rt.frontendBase}/recommendations.html`, { waitUntil: "networkidle" });
      await expect(page.locator("#personalized-recommendations-grid")).toContainText("SmartBuy Hi-Res USB DAC");
      await expect(page.locator("#personalized-recommendations-grid")).not.toContainText("SmartBuy Limited Turntable");
      await expect(page.locator("#trending-ai-picks-grid")).not.toContainText("SmartBuy Limited Turntable");

      // Check Admin AI Analytics telemetry matches real feedback
      const metricsRes = await apiJson("/api/admin/analytics/recommendations", { token: adminToken });
      expect(metricsRes.status).toBe(200);
      expect(metricsRes.json.data.totalClicks).toBeGreaterThanOrEqual(1);
      expect(metricsRes.json.data.insufficientData).toBe(false);

      assertCleanAudit(audit);
    } finally {
      await ctx.close();
    }
  });
});
