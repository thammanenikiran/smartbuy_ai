const fs = require("fs");
const path = require("path");
const globalSetup = require("../global-setup.js");
const globalTeardown = require("../global-teardown.js");
const { getRuntime, apiJson } = require("./test-env.js");

function computeStats(latenciesMs, totalErrors, totalDurationMs) {
  const sorted = [...latenciesMs].sort((a, b) => a - b);
  const count = sorted.length;
  const sum = sorted.reduce((acc, v) => acc + v, 0);
  const pct = (p) => (count ? sorted[Math.min(count - 1, Math.floor((p / 100) * count))] : 0);
  return {
    requests: count,
    errors: totalErrors,
    totalDurationMs: Math.round(totalDurationMs),
    throughputRps: totalDurationMs > 0 ? Number(((count / totalDurationMs) * 1000).toFixed(2)) : 0,
    minMs: count ? Number(sorted[0].toFixed(2)) : 0,
    avgMs: count ? Number((sum / count).toFixed(2)) : 0,
    p50Ms: Number(pct(50).toFixed(2)),
    p95Ms: Number(pct(95).toFixed(2)),
    maxMs: count ? Number(sorted[count - 1].toFixed(2)) : 0
  };
}

async function runConcurrentLoad(name, totalRequests, concurrency, fn) {
  const latencies = [];
  let errors = 0;
  let nextIdx = 0;

  const startWall = performance.now();
  const worker = async () => {
    while (true) {
      const idx = nextIdx++;
      if (idx >= totalRequests) break;
      const t0 = performance.now();
      try {
        const ok = await fn(idx);
        if (!ok) errors++;
      } catch {
        errors++;
      }
      latencies.push(performance.now() - t0);
    }
  };

  await Promise.all(Array.from({ length: concurrency }, worker));
  const wallMs = performance.now() - startWall;
  const stats = computeStats(latencies, errors, wallMs);
  console.log(`[PERF] ${name} (N=${totalRequests}, C=${concurrency}): avg=${stats.avgMs}ms, p95=${stats.p95Ms}ms, rps=${stats.throughputRps}, errors=${stats.errors}`);
  return { scenario: name, concurrency, ...stats };
}

async function main() {
  let startedHere = false;
  if (!fs.existsSync(path.join(__dirname, "..", ".runtime.json"))) {
    await globalSetup();
    startedHere = true;
  }

  const outPath = path.join(__dirname, "..", "test-results", "perf-results.json");
  fs.mkdirSync(path.dirname(outPath), { recursive: true });

  try {
    const rt = getRuntime();
    let adminLogin = null;
    for (let attempt = 0; attempt < 5; attempt++) {
      adminLogin = await apiJson("/api/auth/login", {
        method: "POST",
        body: { email: rt.adminEmail, password: rt.adminPassword }
      });
      if (adminLogin.ok && adminLogin.json?.token) break;
      await new Promise((r) => setTimeout(r, 1000));
    }
    if (!adminLogin?.ok || !adminLogin.json?.token) {
      throw new Error(`Admin login failed in perf benchmark: ${JSON.stringify(adminLogin)}`);
    }
    const adminToken = adminLogin.json.token;

    // Seed clean dataset for load test
    const catRes = await apiJson("/api/admin/categories", {
      method: "POST",
      token: adminToken,
      body: { name: `Perf Audio ${Date.now()}`, description: "Load test category" }
    });
    if (!catRes.ok || !catRes.json?.data?.id) {
      throw new Error(`Category create failed: ${JSON.stringify(catRes)}`);
    }
    const cat = catRes.json.data;

    const productIds = [];
    for (let i = 1; i <= 15; i++) {
      const p = (await apiJson("/api/admin/products", {
        method: "POST",
        token: adminToken,
        body: {
          sku: `PERF-SKU-${i}`,
          name: `SmartBuy Perf Product ${i}`,
          description: "Load benchmark catalog hardware item",
          categoryId: cat.id,
          price: 1000 + i * 250,
          discountPercentage: 5,
          initialStock: 500,
          tags: "perf,audio,wireless"
        }
      })).json.data;
      productIds.push(p.id);
    }

    // Create 15 virtual customer accounts for concurrent Login, Personalized Recommendations & Checkout
    const users = [];
    for (let i = 1; i <= 15; i++) {
      const email = `perf.user${i}@example.com`;
      const phone = `98765400${String(i).padStart(2, "0")}`;
      const password = "PerfUser123!";
      await apiJson("/api/auth/register", { method: "POST", body: { fullName: `Perf User ${i}`, email, phoneNumber: phone, password } });
      const login = await apiJson("/api/auth/login", { method: "POST", body: { email, password } });
      const token = login.json.token;
      const addr = (await apiJson("/api/customers/me/addresses", {
        method: "POST",
        token,
        body: {
          recipientName: `Perf User ${i}`,
          phoneNumber: phone,
          addressLine1: `${i} Tech Park`,
          city: "Bengaluru",
          state: "Karnataka",
          postalCode: "560001",
          country: "India",
          addressType: "HOME",
          default: true
        }
      })).json.data;

      await apiJson("/api/interactions", {
        method: "POST",
        token,
        body: { productId: productIds[0], interactionType: "VIEW", context: "perf_seed" }
      });
      await apiJson("/api/cart/items", {
        method: "POST",
        token,
        body: { productId: productIds[i % productIds.length], quantity: 1 }
      });

      users.push({ email, password, token, addressId: addr.id });
    }

    const benchmarks = [];

    // 1. Product Catalogue Load
    benchmarks.push(
      await runConcurrentLoad("Product Catalogue (GET /api/products)", 100, 20, async () => {
        const res = await fetch(`${rt.apiBase}/api/products?page=0&size=12`);
        return res.ok;
      })
    );

    // 2. Product Search Load
    benchmarks.push(
      await runConcurrentLoad("Product Search (GET /api/products/search?query=Perf)", 100, 20, async () => {
        const res = await fetch(`${rt.apiBase}/api/products/search?query=Perf&page=0&size=12`);
        return res.ok;
      })
    );

    // 3. Login Latency (across valid test accounts)
    benchmarks.push(
      await runConcurrentLoad("Customer Login (POST /api/auth/login - BCrypt 12)", 15, 5, async (idx) => {
        const u = users[idx % users.length];
        const res = await fetch(`${rt.apiBase}/api/auth/login`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: u.email, password: u.password })
        });
        return res.ok;
      })
    );

    // 4. Hybrid Recommendation Engine Load
    benchmarks.push(
      await runConcurrentLoad("Hybrid Personalized Recommendations (GET /api/recommendations/personalized)", 60, 15, async (idx) => {
        const u = users[idx % users.length];
        const res = await fetch(`${rt.apiBase}/api/recommendations/personalized?limit=8`, {
          headers: { Authorization: `Bearer ${u.token}` }
        });
        return res.ok;
      })
    );

    // 5. Concurrent COD Checkout Load (15 unique users checking out simultaneously)
    benchmarks.push(
      await runConcurrentLoad("Concurrent COD Checkout (POST /api/orders/checkout)", 15, 15, async (idx) => {
        const u = users[idx];
        const res = await fetch(`${rt.apiBase}/api/orders/checkout`, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${u.token}`,
            "X-Idempotency-Key": `perf-chk-${idx}-${Date.now()}`
          },
          body: JSON.stringify({ deliveryAddressId: u.addressId, paymentMethod: "COD" })
        });
        return res.ok;
      })
    );

    // 6. High-Concurrency Mixed Catalog + Trending Burst (50 concurrency)
    benchmarks.push(
      await runConcurrentLoad("High-Concurrency Storefront Burst (50 concurrent)", 200, 50, async (idx) => {
        const pathUrl = idx % 2 === 0 ? "/api/products?page=0&size=12" : "/api/recommendations/trending?limit=8";
        const res = await fetch(`${rt.apiBase}${pathUrl}`);
        return res.ok;
      })
    );

    // 7. Database Query Efficiency (Admin Dashboard + Sales Analytics aggregation)
    benchmarks.push(
      await runConcurrentLoad("Admin Dashboard & Sales SQL Aggregation", 30, 5, async (idx) => {
        const ep = idx % 2 === 0 ? "/api/admin/dashboard" : "/api/admin/analytics/sales";
        const res = await fetch(`${rt.apiBase}${ep}`, {
          headers: { Authorization: `Bearer ${adminToken}` }
        });
        return res.ok;
      })
    );

    const report = {
      timestamp: new Date().toISOString(),
      dbMode: rt.dbMode,
      benchmarks
    };
    fs.writeFileSync(outPath, JSON.stringify(report, null, 2));
    console.log("Saved performance results to", outPath);
  } finally {
    if (startedHere) {
      await globalTeardown();
    }
  }
}

main().catch((err) => {
  console.error("Performance benchmark failed:", err);
  process.exit(1);
});
