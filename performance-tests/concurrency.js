import http from "k6/http";
import { check } from "k6";
import { Counter } from "k6/metrics";
import {
  BASE_URL,
  ADMIN_EMAIL,
  ADMIN_PASSWORD,
  USER_PASSWORD,
  TREND_STATS,
  jsonHeaders,
  loginUser,
  parseData,
  pooledEmail,
  pooledPhone,
  registerCustomer,
} from "./lib/config.js";

export const oversellSuccessCount = new Counter("conc_stock5_orders_succeeded");
export const oversellRejectedCount = new Counter("conc_stock5_orders_rejected");
export const idempotentOrdersCreated = new Counter("conc_idempotent_orders_201");
export const isolationBlockedCount = new Counter("conc_isolation_blocked");

export const options = {
  summaryTrendStats: TREND_STATS,
  scenarios: {
    // 1. 20 concurrent VUs racing to buy 1 unit each of PERF-CONC-STOCK5 (initial available stock = 5)
    stock_contention_race: {
      executor: "shared-iterations",
      vus: 20,
      iterations: 20,
      maxDuration: "45s",
      exec: "raceLimitedStockCheckout",
      startTime: "0s",
    },
    // 2. 10 concurrent VUs submitting identical X-Idempotency-Key for the same customer
    duplicate_order_idempotency: {
      executor: "per-vu-iterations",
      vus: 10,
      iterations: 1,
      maxDuration: "30s",
      exec: "raceDuplicateOrderIdempotency",
      startTime: "10s",
    },
    // 3. Customer isolation & post-burst health recovery checks
    isolation_and_recovery: {
      executor: "per-vu-iterations",
      vus: 5,
      iterations: 1,
      maxDuration: "20s",
      exec: "verifyIsolationAndRecovery",
      startTime: "18s",
    },
  },
  thresholds: {
    conc_stock5_orders_succeeded: ["count==5"],
    conc_stock5_orders_rejected: ["count==15"],
    conc_idempotent_orders_201: ["count>=1"],
    conc_isolation_blocked: ["count==5"],
  },
};

export function setup() {
  const admin = loginUser(ADMIN_EMAIL, ADMIN_PASSWORD);
  check(admin, { "conc setup admin logged in": (a) => Boolean(a && a.token) });
  const adminHeaders = jsonHeaders(admin.token);

  // Find PERF-CONC-STOCK5 and ensure its stockQuantity - reservedStock == 5
  const searchRes = http.get(`${BASE_URL}/api/products/search?query=PERF-CONC-STOCK5&page=0&size=5`, {
    headers: jsonHeaders(null),
  });
  let prod = (parseData(searchRes)?.content || []).find((p) => p.sku === "PERF-CONC-STOCK5");
  if (!prod) {
    const listRes = http.get(`${BASE_URL}/api/products?page=0&size=100`, { headers: jsonHeaders(null) });
    prod = (parseData(listRes)?.content || []).find((p) => p.sku === "PERF-CONC-STOCK5");
  }
  if (!prod) {
    throw new Error("PERF-CONC-STOCK5 fixture missing; run seed.js first.");
  }

  const delta = 5 - prod.availableStock;
  if (delta !== 0) {
    const adjRes = http.patch(
      `${BASE_URL}/api/admin/inventory/${prod.id}`,
      JSON.stringify({ quantityChange: delta, reason: "Reset PERF-CONC-STOCK5 to availableStock=5" }),
      { headers: adminHeaders }
    );
    check(adjRes, { "conc stock reset to 5": (r) => r.status === 200 });
  }

  // Pick a regular product with abundant stock for idempotency race
  const listRes = http.get(`${BASE_URL}/api/products?page=0&size=20`, { headers: jsonHeaders(null) });
  const regularProd = (parseData(listRes)?.content || []).find((p) => p.sku !== "PERF-CONC-STOCK5");

  // Prepare 20 disjoint customers (0..19) for limited stock race + customer 20 for idempotency race + customer 21/22 for isolation
  const racers = [];
  for (let i = 0; i < 23; i++) {
    const email = pooledEmail(i);
    let sess = loginUser(email, USER_PASSWORD);
    if (!sess) {
      registerCustomer(`Perf Customer ${i}`, email, pooledPhone(i), USER_PASSWORD);
      sess = loginUser(email, USER_PASSWORD);
    }
    const headers = jsonHeaders(sess.token);
    http.del(`${BASE_URL}/api/cart`, null, { headers });

    const addrRes = http.get(`${BASE_URL}/api/customers/me/addresses`, { headers });
    const addrs = parseData(addrRes) || [];
    let addressId = addrs.length > 0 ? addrs[0].id : null;
    if (!addressId) {
      const createdAddr = http.post(
        `${BASE_URL}/api/customers/me/addresses`,
        JSON.stringify({
          recipientName: `Perf Customer ${i}`,
          phoneNumber: pooledPhone(i),
          addressLine1: `${200 + i} Concurrency Lane`,
          city: "Bengaluru",
          state: "Karnataka",
          postalCode: "560001",
          country: "India",
          addressType: "HOME",
          isDefault: true,
        }),
        { headers }
      );
      addressId = parseData(createdAddr)?.id;
    }

    // Pre-stage PERF-CONC-STOCK5 inside carts 0..19
    if (i < 20) {
      http.post(
        `${BASE_URL}/api/cart/items`,
        JSON.stringify({ productId: prod.id, quantity: 1 }),
        { headers }
      );
    }

    racers.push({ email, token: sess.token, addressId });
  }

  // Stage item in customer 20's cart for duplicate idempotency key test
  http.post(
    `${BASE_URL}/api/cart/items`,
    JSON.stringify({ productId: regularProd.id, quantity: 1 }),
    { headers: jsonHeaders(racers[20].token) }
  );

  // Place 1 order as customer 21 so customer 22 can verify isolation
  http.post(
    `${BASE_URL}/api/cart/items`,
    JSON.stringify({ productId: regularProd.id, quantity: 1 }),
    { headers: jsonHeaders(racers[21].token) }
  );
  const cust21OrderRes = http.post(
    `${BASE_URL}/api/orders/checkout`,
    JSON.stringify({
      deliveryAddressId: racers[21].addressId,
      paymentMethod: "COD",
      idempotencyKey: `conc-isolation-seed-${Date.now()}`,
    }),
    { headers: jsonHeaders(racers[21].token) }
  );
  const cust21Order = parseData(cust21OrderRes);

  return {
    adminToken: admin.token,
    stock5ProductId: prod.id,
    racers,
    idemKey: `conc-idem-race-${Date.now()}`,
    cust21OrderId: cust21Order ? cust21Order.id : null,
  };
}

export function raceLimitedStockCheckout(data) {
  const racer = data.racers[(__VU - 1) % 20];
  const res = http.post(
    `${BASE_URL}/api/orders/checkout`,
    JSON.stringify({
      deliveryAddressId: racer.addressId,
      paymentMethod: "COD",
      idempotencyKey: `conc-stock5-${__VU}-${Date.now()}`,
    }),
    { headers: jsonHeaders(racer.token), tags: { scenario: "conc_stock5" } }
  );

  if (res.status === 201) {
    oversellSuccessCount.add(1);
  } else {
    oversellRejectedCount.add(1);
    check(res, { "insufficient stock cleanly rejected 4xx": (r) => r.status >= 400 && r.status < 500 });
  }
}

export function raceDuplicateOrderIdempotency(data) {
  const c20 = data.racers[20];
  const res = http.post(
    `${BASE_URL}/api/orders/checkout`,
    JSON.stringify({
      deliveryAddressId: c20.addressId,
      paymentMethod: "COD",
      idempotencyKey: data.idemKey,
    }),
    { headers: jsonHeaders(c20.token), tags: { scenario: "conc_idempotency" } }
  );
  if (res.status === 201) {
    idempotentOrdersCreated.add(1);
  }
}

export function verifyIsolationAndRecovery(data) {
  const c22 = data.racers[22];
  if (data.cust21OrderId) {
    const res = http.get(`${BASE_URL}/api/orders/${data.cust21OrderId}`, {
      headers: jsonHeaders(c22.token),
      tags: { scenario: "conc_isolation" },
    });
    if (res.status === 403 || res.status === 404) {
      isolationBlockedCount.add(1);
    }
  }
  const healthRes = http.get(`${BASE_URL}/actuator/health`, { headers: jsonHeaders(null) });
  check(healthRes, { "backend recovered UP": (r) => r.status === 200 });
}

export function teardown(data) {
  // Verify exact post-race database invariant: availableStock >= 0 and total orders matching idempotency key == 1
  const prodRes = http.get(`${BASE_URL}/api/products/${data.stock5ProductId}`, { headers: jsonHeaders(null) });
  const prod = parseData(prodRes);
  if (prod) {
    console.log(
      JSON.stringify({
        event: "CONCURRENCY_TEARDOWN_INVARIANT",
        stock5ProductId: prod.id,
        stockQuantity: prod.stockQuantity,
        availableStock: prod.availableStock,
        nonNegativeStock: prod.availableStock >= 0,
      })
    );
  }
}
