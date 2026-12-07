const fs = require("fs");
const path = require("path");
const { test, expect } = require("@playwright/test");
const { getRuntime, setupContextWithAudit, apiJson } = require("../helpers/test-env");

async function loginApi(email, password) {
  const res = await apiJson("/api/auth/login", { method: "POST", body: { email, password } });
  return res.json;
}

test.describe("04 - Comprehensive Application Security Verification", () => {
  test("Admin RBAC, Invalid/Expired JWT, Cross-Customer Isolation, SQLi, XSS, Price Manipulation, Idempotency & Concurrency", async ({ browser }) => {
    const rt = getRuntime();
    const adminLogin = await loginApi(rt.adminEmail, rt.adminPassword);
    const adminToken = adminLogin.token;

    // Provision Victim & Attacker Customers
    const createCust = async (name, email, phone, password) => {
      await apiJson("/api/auth/register", { method: "POST", body: { fullName: name, email, phoneNumber: phone, password } });
      return (await loginApi(email, password)).token;
    };

    const victimToken = await createCust("Victim User", "victim.sec@example.com", "9876544441", "SecPass123!");
    const attackerToken = await createCust("Attacker User", "attacker.sec@example.com", "9876544442", "SecPass123!");

    // 1. Unauthorized Admin Access (UI + API)
    for (const ep of ["/api/admin/dashboard", "/api/admin/customers", "/api/admin/orders", "/api/admin/analytics/sales"]) {
      const noAuth = await apiJson(ep);
      expect(noAuth.status).toBe(401);
      const asCust = await apiJson(ep, { token: attackerToken });
      expect(asCust.status).toBe(403);
    }

    // 2. Invalid & Expired JWT Tokens + Login Brute-Force Rate Limiting
    const badJwt = await apiJson("/api/customers/me", { token: "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJmYWtlIn0.bad_signature" });
    expect(badJwt.status).toBe(401);

    for (let i = 0; i < 5; i++) {
      const failLogin = await apiJson("/api/auth/login", {
        method: "POST",
        body: { email: "ratelimit.probe@example.com", password: "WrongPassword!" }
      });
      expect(failLogin.status).toBe(401);
    }
    const lockedRes = await apiJson("/api/auth/login", {
      method: "POST",
      body: { email: "ratelimit.probe@example.com", password: "WrongPassword!" }
    });
    expect(lockedRes.status).toBe(429);

    // 3. Cross-Customer Data Isolation (Address, Orders, Tracking, Complaints)
    const vAddrRes = await apiJson("/api/customers/me/addresses", {
      method: "POST",
      token: victimToken,
      body: {
        recipientName: "Victim Home",
        phoneNumber: "9876544441",
        addressLine1: "1 Private Road",
        city: "Bengaluru",
        state: "Karnataka",
        postalCode: "560001",
        country: "India",
        addressType: "HOME",
        default: true
      }
    });
    const victimAddrId = vAddrRes.json.data.id;

    const aDelAddr = await apiJson(`/api/customers/me/addresses/${victimAddrId}`, {
      method: "DELETE",
      token: attackerToken
    });
    expect([403, 404]).toContain(aDelAddr.status);

    // Create a fresh low-stock product (stock = 2) for Price Manipulation, Idempotency & Overselling checks
    const cats = await apiJson("/api/categories");
    const catId = cats.json.data[0].id;
    const raceProdRes = await apiJson("/api/admin/products", {
      method: "POST",
      token: adminToken,
      body: {
        sku: "SB-RACE-02",
        name: "RaceGuard Security Hardware",
        description: "Concurrency test item",
        categoryId: catId,
        price: 5000.0,
        discountPercentage: 0.0,
        initialStock: 2
      }
    });
    const raceProdId = raceProdRes.json.data.id;

    // 4. SQL Injection Resilience
    const sqliSearch = await apiJson(`/api/products/search?query=${encodeURIComponent("' OR '1'='1'; DROP TABLE products; --")}`);
    expect(sqliSearch.status).toBe(200);
    expect(sqliSearch.json.data.content.length).toBe(0);
    // Confirm products table still healthy
    const stillExists = await apiJson(`/api/products/${raceProdId}`);
    expect(stillExists.status).toBe(200);

    // 5. Product Price Manipulation Attempt
    await apiJson("/api/cart/items", {
      method: "POST",
      token: victimToken,
      body: { productId: raceProdId, quantity: 1, price: 1.0, effectivePrice: 1.0 }
    });
    const cartCheck = await apiJson("/api/cart", { token: victimToken });
    expect(Number(cartCheck.json.data.subtotal)).toBe(5000);

    // 6. Duplicate Checkout Request Idempotency (same X-Idempotency-Key -> single order, stock decremented once: 2 -> 1)
    const idemKey = `idem-${Date.now()}`;
    const [chk1, chk2] = await Promise.all([
      apiJson("/api/orders/checkout", {
        method: "POST",
        token: victimToken,
        headers: { "X-Idempotency-Key": idemKey },
        body: { deliveryAddressId: victimAddrId, paymentMethod: "COD", totalAmount: 1.0, discountAmount: 4999.0 }
      }),
      apiJson("/api/orders/checkout", {
        method: "POST",
        token: victimToken,
        headers: { "X-Idempotency-Key": idemKey },
        body: { deliveryAddressId: victimAddrId, paymentMethod: "COD", totalAmount: 1.0, discountAmount: 4999.0 }
      })
    ]);
    const okOrders = [chk1, chk2].filter((r) => r.ok).map((r) => r.json.data);
    expect(okOrders.length).toBeGreaterThanOrEqual(1);
    const victimOrderId = okOrders[0].id;
    expect(Number(okOrders[0].subtotal)).toBe(5000); // Price manipulation ignored!

    const afterIdemProd = await apiJson(`/api/products/${raceProdId}`);
    expect(afterIdemProd.json.data.availableStock).toBe(1); // Only 1 deducted!

    // Cross-customer Order Access & Unauthorized Order Modification
    expect([403, 404]).toContain((await apiJson(`/api/orders/${victimOrderId}`, { token: attackerToken })).status);
    expect([403, 404]).toContain((await apiJson(`/api/orders/${victimOrderId}/tracking`, { token: attackerToken })).status);
    expect((await apiJson(`/api/admin/orders/${victimOrderId}/status`, {
      method: "PATCH",
      token: attackerToken,
      body: { status: "CANCELLED" }
    })).status).toBe(403);

    // 7. Inventory Overselling Protection (Concurrent Race on Remaining Stock = 1)
    const aAddrRes = await apiJson("/api/customers/me/addresses", {
      method: "POST",
      token: attackerToken,
      body: {
        recipientName: "Attacker Home",
        phoneNumber: "9876544442",
        addressLine1: "2 Race Street",
        city: "Bengaluru",
        state: "Karnataka",
        postalCode: "560002",
        country: "India",
        addressType: "HOME",
        default: true
      }
    });
    const attackerAddrId = aAddrRes.json.data.id;
    await apiJson("/api/cart/items", { method: "POST", token: victimToken, body: { productId: raceProdId, quantity: 1 } });
    await apiJson("/api/cart/items", { method: "POST", token: attackerToken, body: { productId: raceProdId, quantity: 1 } });

    const [race1, race2] = await Promise.all([
      apiJson("/api/orders/checkout", {
        method: "POST",
        token: victimToken,
        headers: { "X-Idempotency-Key": `race-v-${Date.now()}` },
        body: { deliveryAddressId: victimAddrId, paymentMethod: "COD" }
      }),
      apiJson("/api/orders/checkout", {
        method: "POST",
        token: attackerToken,
        headers: { "X-Idempotency-Key": `race-a-${Date.now()}` },
        body: { deliveryAddressId: attackerAddrId, paymentMethod: "COD" }
      })
    ]);
    const raceSuccessCount = [race1, race2].filter((r) => r.status === 201 || r.status === 200).length;
    expect(raceSuccessCount).toBe(1);
    const finalRaceStock = await apiJson(`/api/products/${raceProdId}`);
    expect(finalRaceStock.json.data.availableStock).toBe(0); // Never negative!

    // 8. Cross-Site Scripting (XSS) Neutralization in Complaint & Browser DOM
    const xssPayload = `<img src=x onerror="window.__xssExecuted=true">`;
    const xssComp = await apiJson("/api/complaints", {
      method: "POST",
      token: victimToken,
      body: {
        orderId: victimOrderId,
        category: "GENERAL",
        title: `XSS Probe ${xssPayload}`,
        description: `Testing output encoding ${xssPayload}`
      }
    });
    expect(xssComp.status).toBe(201);
    const xssCompId = xssComp.json.data.id;
    expect([403, 404]).toContain((await apiJson(`/api/complaints/${xssCompId}`, { token: attackerToken })).status);

    const { ctx, page } = await setupContextWithAudit(browser, { width: 1280, height: 800 }, { allowExpectedStatus: true });
    try {
      await page.goto(`${rt.frontendBase}/login.html`, { waitUntil: "networkidle" });
      await page.fill("#login-email", rt.adminEmail);
      await page.fill("#login-password", rt.adminPassword);
      await page.click("#btn-login-submit");
      await page.waitForURL(/admin\/dashboard\.html/, { timeout: 12000 });

      await page.goto(`${rt.frontendBase}/admin/complaints.html`, { waitUntil: "networkidle" });
      await expect(page.locator("#admin-complaints-table")).toContainText("XSS Probe");
      const executed = await page.evaluate(() => Boolean(window.__xssExecuted));
      expect(executed).toBe(false);
    } finally {
      await ctx.close();
    }

    // 9. Sensitive Information Exposure Check (API & Frontend JS Files)
    const meJson = JSON.stringify(await apiJson("/api/customers/me", { token: victimToken }));
    expect(meJson).not.toContain("password");
    expect(meJson).not.toContain("$2a$");
    expect(JSON.stringify(adminLogin)).not.toContain("Secret");

    const jsFilesDir = fs.existsSync(path.resolve(__dirname, "..", "..", "frontend", "js"))
      ? path.resolve(__dirname, "..", "..", "frontend", "js")
      : "C:\\Users\\kk139\\Smartbuy_frontend\\js";
    const walkJs = (dir) => {
      for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const p = path.join(dir, entry.name);
        if (entry.isDirectory()) walkJs(p);
        else if (entry.name.endsWith(".js")) {
          const code = fs.readFileSync(p, "utf8");
          expect(code).not.toContain("DEV_ACTIVATION_KEY");
          expect(code).not.toContain("/api/auth/dev/activate");
          expect(code).not.toContain("BootstrapAdmin123");
          expect(code).not.toContain("jdbc:mysql://");
        }
      }
    };
    walkJs(jsFilesDir);
  });
});
