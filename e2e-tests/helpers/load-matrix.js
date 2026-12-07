const fs = require("fs");
const path = require("path");
const { execSync } = require("child_process");
const globalSetup = require("../global-setup.js");
const globalTeardown = require("../global-teardown.js");
const { getRuntime, apiJson } = require("./test-env.js");

function computeStats(latenciesMs, totalErrors, totalDurationMs, statusCounts) {
  const sorted = [...latenciesMs].sort((a, b) => a - b);
  const count = sorted.length;
  const sum = sorted.reduce((acc, v) => acc + v, 0);
  const pct = (p) => (count ? sorted[Math.min(count - 1, Math.floor((p / 100) * count))] : 0);
  return {
    requests: count,
    errors: totalErrors,
    errorRatePct: count ? Number(((totalErrors / count) * 100).toFixed(2)) : 0,
    totalDurationMs: Math.round(totalDurationMs),
    throughputRps: totalDurationMs > 0 ? Number(((count / totalDurationMs) * 1000).toFixed(2)) : 0,
    minMs: count ? Number(sorted[0].toFixed(2)) : 0,
    avgMs: count ? Number((sum / count).toFixed(2)) : 0,
    p95Ms: Number(pct(95).toFixed(2)),
    p99Ms: Number(pct(99).toFixed(2)),
    maxMs: count ? Number(sorted[count - 1].toFixed(2)) : 0,
    statusCounts
  };
}

function sampleBackendProcess(pid) {
  try {
    const out = execSync(
      `powershell -NoProfile -Command "$p = Get-Process -Id ${pid} -ErrorAction SilentlyContinue; if ($p) { Write-Output ('{0}|{1}' -f [math]::Round($p.CPU, 3), [math]::Round($p.WorkingSet64 / 1MB, 2)) }"`,
      { encoding: "utf8" }
    ).trim();
    if (!out) return null;
    const [cpuSec, memMb] = out.split("|").map(Number);
    return { cpuSecondsTotal: cpuSec, workingSetMb: memMb };
  } catch {
    return null;
  }
}

async function sampleHikari(apiBase, adminToken) {
  try {
    const headers = { Authorization: `Bearer ${adminToken}` };
    const [activeR, pendingR, maxR, memR, cpuR] = await Promise.all([
      fetch(`${apiBase}/actuator/metrics/hikaricp.connections.active`, { headers }),
      fetch(`${apiBase}/actuator/metrics/hikaricp.connections.pending`, { headers }),
      fetch(`${apiBase}/actuator/metrics/hikaricp.connections.max`, { headers }),
      fetch(`${apiBase}/actuator/metrics/jvm.memory.used`, { headers }),
      fetch(`${apiBase}/actuator/metrics/process.cpu.usage`, { headers })
    ]);
    const val = async (r) => (r.ok ? (await r.json())?.measurements?.[0]?.value ?? null : null);
    const jvmBytes = await val(memR);
    const procCpu = await val(cpuR);
    return {
      hikariActive: await val(activeR),
      hikariPending: await val(pendingR),
      hikariMax: await val(maxR),
      jvmMemoryMb: jvmBytes !== null ? Number((jvmBytes / (1024 * 1024)).toFixed(2)) : null,
      processCpuPct: procCpu !== null ? Number((procCpu * 100).toFixed(2)) : null
    };
  } catch {
    return null;
  }
}

async function runStage(name, totalRequests, concurrency, fn) {
  const latencies = [];
  const statusCounts = {};
  let errors = 0;
  let nextIdx = 0;

  const startWall = performance.now();
  const worker = async () => {
    while (true) {
      const idx = nextIdx++;
      if (idx >= totalRequests) break;
      const t0 = performance.now();
      try {
        const status = await fn(idx);
        statusCounts[status] = (statusCounts[status] || 0) + 1;
        if (status < 200 || status >= 400) errors++;
      } catch {
        statusCounts.NETWORK_ERR = (statusCounts.NETWORK_ERR || 0) + 1;
        errors++;
      }
      latencies.push(performance.now() - t0);
    }
  };

  await Promise.all(Array.from({ length: concurrency }, worker));
  const wallMs = performance.now() - startWall;
  const stats = computeStats(latencies, errors, wallMs, statusCounts);
  console.log(`[LOAD c=${concurrency}] ${name}: N=${stats.requests}, avg=${stats.avgMs}ms, p95=${stats.p95Ms}ms, p99=${stats.p99Ms}ms, rps=${stats.throughputRps}, err=${stats.errors}`);
  return { scenario: name, concurrency, ...stats };
}

async function main() {
  const label = process.argv[2] || "baseline";
  const outFile = process.argv[3] || `${label}-load-matrix.json`;

  await globalSetup();
  const outPath = path.join(__dirname, "..", "test-results", outFile);
  fs.mkdirSync(path.dirname(outPath), { recursive: true });

  try {
    const rt = getRuntime();
    let adminLogin = null;
    for (let i = 0; i < 5; i++) {
      adminLogin = await apiJson("/api/auth/login", {
        method: "POST",
        body: { email: rt.adminEmail, password: rt.adminPassword }
      });
      if (adminLogin.ok && adminLogin.json?.token) break;
      await new Promise((r) => setTimeout(r, 1000));
    }
    const adminToken = adminLogin.json.token;

    // Seed realistic catalog: 3 categories, 2 brands, 30 products, 25 users with interactions & carts
    const catIds = [];
    for (const cname of ["Audio & ANC", "Laptops & Compute", "Smart Wearables"]) {
      const c = await apiJson("/api/admin/categories", {
        method: "POST",
        token: adminToken,
        body: { name: cname, description: `${cname} hardware` }
      });
      catIds.push(c.json.data.id);
    }

    const brandIds = [];
    for (const bname of ["Sony", "Apple", "Asus"]) {
      const b = await apiJson("/api/admin/brands", {
        method: "POST",
        token: adminToken,
        body: { name: bname, description: `${bname} electronics` }
      });
      brandIds.push(b.json.data.id);
    }

    const prodIds = [];
    for (let i = 1; i <= 30; i++) {
      const p = await apiJson("/api/admin/products", {
        method: "POST",
        token: adminToken,
        body: {
          sku: `LOAD-SKU-${i}`,
          name: `SmartBuy Load Item ${i}`,
          description: "High performance benchmark hardware SKU",
          categoryId: catIds[i % catIds.length],
          brandId: brandIds[i % brandIds.length],
          price: 1500 + i * 200,
          discountPercentage: i % 3 === 0 ? 10 : 0,
          initialStock: 1000,
          tags: "perf,audio,wireless,smartbuy",
          imageUrls: [`https://example.com/img-${i}.jpg`]
        }
      });
      prodIds.push(p.json.data.id);
    }

    const users = [];
    for (let i = 1; i <= 25; i++) {
      const email = `load.user${i}@example.com`;
      const phone = `987659${String(i).padStart(4, "0")}`;
      const password = "LoadPass123!";
      await apiJson("/api/auth/register", { method: "POST", body: { fullName: `Load User ${i}`, email, phoneNumber: phone, password } });
      const l = await apiJson("/api/auth/login", { method: "POST", body: { email, password } });
      const token = l.json.token;

      const addr = await apiJson("/api/customers/me/addresses", {
        method: "POST",
        token,
        body: {
          recipientName: `Load User ${i}`,
          phoneNumber: phone,
          addressLine1: `${i} Cloud Boulevard`,
          city: "Bengaluru",
          state: "Karnataka",
          postalCode: "560001",
          country: "India",
          addressType: "HOME",
          default: true
        }
      });

      await apiJson("/api/interactions", {
        method: "POST",
        token,
        body: { productId: prodIds[i % 5], interactionType: "VIEW", context: "load_seed" }
      });
      await apiJson("/api/interactions", {
        method: "POST",
        token,
        body: { productId: prodIds[(i + 1) % 5], interactionType: "PURCHASE", context: "load_seed" }
      });

      users.push({ email, password, token, addressId: addr.json.data.id });
    }

    const procBefore = sampleBackendProcess(rt.backendPid);
    const tMatrixStart = performance.now();

    const tiers = [];
    for (const c of [10, 25, 50, 100]) {
      const n = c * 4;
      tiers.push(await runStage("Catalogue (GET /api/products)", n, c, async () => {
        return (await fetch(`${rt.apiBase}/api/products?page=0&size=20`)).status;
      }));
      tiers.push(await runStage("Search (GET /api/products/search)", n, c, async () => {
        return (await fetch(`${rt.apiBase}/api/products/search?query=Load&page=0&size=20`)).status;
      }));
      tiers.push(await runStage("Recommendations (GET /api/recommendations/personalized)", Math.max(c, Math.min(n, 200)), c, async (idx) => {
        const u = users[idx % users.length];
        return (await fetch(`${rt.apiBase}/api/recommendations/personalized?limit=10`, {
          headers: { Authorization: `Bearer ${u.token}` }
        })).status;
      }));
    }

    // Login, Cart, Checkout & Analytics benchmarks
    const endpointStages = [];
    endpointStages.push(await runStage("Login (POST /api/auth/login)", 25, 10, async (idx) => {
      const u = users[idx % users.length];
      return (await fetch(`${rt.apiBase}/api/auth/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: u.email, password: u.password })
      })).status;
    }));

    endpointStages.push(await runStage("Cart Add/Get (POST /api/cart/items)", 25, 25, async (idx) => {
      const u = users[idx % users.length];
      return (await fetch(`${rt.apiBase}/api/cart/items`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${u.token}` },
        body: JSON.stringify({ productId: prodIds[(idx + 6) % prodIds.length], quantity: 1 })
      })).status;
    }));

    endpointStages.push(await runStage("Concurrent Checkout (POST /api/orders/checkout)", 25, 25, async (idx) => {
      const u = users[idx % users.length];
      return (await fetch(`${rt.apiBase}/api/orders/checkout`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${u.token}`,
          "X-Idempotency-Key": `load-${label}-${idx}-${Date.now()}`
        },
        body: JSON.stringify({ deliveryAddressId: u.addressId, paymentMethod: "COD" })
      })).status;
    }));

    endpointStages.push(await runStage("Admin Analytics (GET /api/admin/dashboard + /sales + /deliveries)", 60, 10, async (idx) => {
      const eps = ["/api/admin/dashboard", "/api/admin/analytics/sales", "/api/admin/analytics/delivery"];
      return (await fetch(`${rt.apiBase}${eps[idx % eps.length]}`, {
        headers: { Authorization: `Bearer ${adminToken}` }
      })).status;
    }));

    const totalWallSec = (performance.now() - tMatrixStart) / 1000;
    const procAfter = sampleBackendProcess(rt.backendPid);
    const actuatorMetrics = await sampleHikari(rt.apiBase, adminToken);

    const cpuDeltaSec = procBefore && procAfter ? Number((procAfter.cpuSecondsTotal - procBefore.cpuSecondsTotal).toFixed(3)) : null;

    const output = {
      label,
      timestamp: new Date().toISOString(),
      dbMode: rt.dbMode,
      totalBenchmarkDurationSec: Number(totalWallSec.toFixed(2)),
      processTelemetry: {
        before: procBefore,
        after: procAfter,
        cpuSecondsConsumed: cpuDeltaSec
      },
      actuatorMetrics,
      concurrencyTiers: tiers,
      endpointStages
    };

    fs.writeFileSync(outPath, JSON.stringify(output, null, 2));
    console.log("Saved load matrix to", outPath);
  } finally {
    await globalTeardown();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
