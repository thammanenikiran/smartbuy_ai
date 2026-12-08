import http from "k6/http";
import { check, group } from "k6";
import { Trend } from "k6/metrics";
import {
  BASE_URL,
  USER_PASSWORD,
  jsonHeaders,
  loginUser,
  parseData,
  registerCustomer,
} from "./config.js";

export const catalogTrend = new Trend("sb_catalog_duration_ms", true);
export const searchTrend = new Trend("sb_search_duration_ms", true);
export const detailTrend = new Trend("sb_detail_duration_ms", true);
export const aiTrend = new Trend("sb_ai_duration_ms", true);
export const authTrend = new Trend("sb_auth_duration_ms", true);
export const wishlistTrend = new Trend("sb_wishlist_duration_ms", true);
export const cartTrend = new Trend("sb_cart_duration_ms", true);
export const checkoutTrend = new Trend("sb_checkout_duration_ms", true);
export const trackingTrend = new Trend("sb_tracking_duration_ms", true);
export const adminTrend = new Trend("sb_admin_duration_ms", true);
export const frontendTrend = new Trend("sb_frontend_duration_ms", true);

const SEARCH_TERMS = ["Laptop", "ANC", "Monitor", "OLED", "Mechanical", "USB-C", "AeroBook", "SoundPulse"];

export function pickSafeProducts(data) {
  return (data.products || []).filter((p) => p.sku !== "PERF-CONC-STOCK5");
}

export function runBrowseAndCatalog(data) {
  group("scenario_catalog_browsing", () => {
    const r1 = http.get(`${BASE_URL}/api/products?page=0&size=20&sort=createdAt`, {
      headers: jsonHeaders(null),
      tags: { scenario: "catalog_list" },
    });
    catalogTrend.add(r1.timings.duration);
    check(r1, { "catalog list 200": (r) => r.status === 200 });

    const r2 = http.get(`${BASE_URL}/api/categories`, {
      headers: jsonHeaders(null),
      tags: { scenario: "categories" },
    });
    catalogTrend.add(r2.timings.duration);
    check(r2, { "categories 200": (r) => r.status === 200 });

    const r3 = http.get(`${BASE_URL}/api/brands`, {
      headers: jsonHeaders(null),
      tags: { scenario: "brands" },
    });
    catalogTrend.add(r3.timings.duration);
    check(r3, { "brands 200": (r) => r.status === 200 });
  });
}

export function runSearchAndFilter(data, customer) {
  const term = SEARCH_TERMS[(__VU + __ITER) % SEARCH_TERMS.length];
  const cat = data.categories.length > 0 ? data.categories[(__VU + __ITER) % data.categories.length] : null;
  group("scenario_search_and_filter", () => {
    const r1 = http.get(`${BASE_URL}/api/products/search?query=${encodeURIComponent(term)}&page=0&size=20`, {
      headers: jsonHeaders(customer ? customer.token : null),
      tags: { scenario: "product_search" },
    });
    searchTrend.add(r1.timings.duration);
    check(r1, { "product search 200": (r) => r.status === 200 });

    const catParam = cat ? `&categoryId=${cat.id}` : "";
    const r2 = http.get(
      `${BASE_URL}/api/products?page=0&size=20${catParam}&minPrice=50&maxPrice=2500&minRating=0&inStockOnly=true`,
      { headers: jsonHeaders(null), tags: { scenario: "product_filter" } }
    );
    searchTrend.add(r2.timings.duration);
    check(r2, { "product filter 200": (r) => r.status === 200 });
  });
}

export function runProductDetails(data, customer) {
  const safeProducts = pickSafeProducts(data);
  if (safeProducts.length === 0) return;
  const prod = safeProducts[(__VU + __ITER) % safeProducts.length];
  group("scenario_product_details", () => {
    const r1 = http.get(`${BASE_URL}/api/products/${prod.id}`, {
      headers: jsonHeaders(customer ? customer.token : null),
      tags: { scenario: "product_detail" },
    });
    detailTrend.add(r1.timings.duration);
    check(r1, { "product detail 200": (r) => r.status === 200 });

    const r2 = http.get(`${BASE_URL}/api/products/${prod.id}/reviews?page=0&size=10`, {
      headers: jsonHeaders(null),
      tags: { scenario: "product_reviews" },
    });
    detailTrend.add(r2.timings.duration);
    check(r2, { "product reviews 200": (r) => r.status === 200 });

    const r3 = http.get(`${BASE_URL}/api/products/${prod.id}/related?limit=6`, {
      headers: jsonHeaders(null),
      tags: { scenario: "product_related" },
    });
    detailTrend.add(r3.timings.duration);
    check(r3, { "product related 200": (r) => r.status === 200 });
  });
}

export function runAiRecommendations(data, customer) {
  const safeProducts = pickSafeProducts(data);
  const prod = safeProducts.length > 0 ? safeProducts[(__VU + __ITER) % safeProducts.length] : null;
  group("scenario_ai_recommendations", () => {
    if (customer && customer.token) {
      const rPers = http.get(`${BASE_URL}/api/recommendations/personalized?limit=10`, {
        headers: jsonHeaders(customer.token),
        tags: { scenario: "ai_personalized" },
      });
      aiTrend.add(rPers.timings.duration);
      check(rPers, { "ai personalized 200": (r) => r.status === 200 });
    }
    const rTrend = http.get(`${BASE_URL}/api/recommendations/trending?limit=10`, {
      headers: jsonHeaders(null),
      tags: { scenario: "ai_trending" },
    });
    aiTrend.add(rTrend.timings.duration);
    check(rTrend, { "ai trending 200": (r) => r.status === 200 });

    if (prod) {
      const rSim = http.get(`${BASE_URL}/api/recommendations/similar/${prod.id}?limit=6`, {
        headers: jsonHeaders(null),
        tags: { scenario: "ai_similar" },
      });
      aiTrend.add(rSim.timings.duration);
      check(rSim, { "ai similar 200": (r) => r.status === 200 });

      const rFbt = http.get(`${BASE_URL}/api/recommendations/frequently-bought-together/${prod.id}?limit=4`, {
        headers: jsonHeaders(null),
        tags: { scenario: "ai_fbt" },
      });
      aiTrend.add(rFbt.timings.duration);
      check(rFbt, { "ai fbt 200": (r) => r.status === 200 });
    }
  });
}

export function runFrontendStatic() {
  group("scenario_frontend_assets", () => {
    const r1 = http.get(`${BASE_URL}/products.html`, {
      headers: { "Accept-Encoding": "gzip, deflate" },
      tags: { scenario: "fe_html" },
    });
    frontendTrend.add(r1.timings.duration);
    check(r1, { "frontend products html 200": (r) => r.status === 200 });

    const r2 = http.get(`${BASE_URL}/css/style.css`, {
      headers: { "Accept-Encoding": "gzip, deflate" },
      tags: { scenario: "fe_css" },
    });
    frontendTrend.add(r2.timings.duration);
    check(r2, { "frontend css 200": (r) => r.status === 200 });

    const r3 = http.get(`${BASE_URL}/js/pages/products.js`, {
      headers: { "Accept-Encoding": "gzip, deflate" },
      tags: { scenario: "fe_js" },
    });
    frontendTrend.add(r3.timings.duration);
    check(r3, { "frontend js 200": (r) => r.status === 200 });
  });
}

export function runWishlistFlow(data, customer) {
  const safeProducts = pickSafeProducts(data);
  if (!customer || safeProducts.length === 0) return;
  const headers = jsonHeaders(customer.token);
  group("scenario_wishlist", () => {
    const rGet = http.get(`${BASE_URL}/api/wishlist`, { headers, tags: { scenario: "wishlist_get" } });
    wishlistTrend.add(rGet.timings.duration);
    check(rGet, { "wishlist get 200": (r) => r.status === 200 });
    const parsed = parseData(rGet);
    const existing = Array.isArray(parsed) ? parsed : [];

    const existingProdIds = new Set(existing.map((item) => item.productId));
    const target = safeProducts.find((p) => !existingProdIds.has(p.id));
    if (target) {
      const rAdd = http.post(`${BASE_URL}/api/wishlist/items`, JSON.stringify({ productId: target.id }), {
        headers,
        tags: { scenario: "wishlist_add" },
      });
      wishlistTrend.add(rAdd.timings.duration);
      check(rAdd, { "wishlist add 201 or 409": (r) => r.status === 201 || r.status === 409 });
      const added = parseData(rAdd);
      if (added && added.id) {
        const rDel = http.del(`${BASE_URL}/api/wishlist/items/${added.id}`, null, {
          headers,
          tags: { scenario: "wishlist_remove" },
        });
        wishlistTrend.add(rDel.timings.duration);
        check(rDel, { "wishlist delete 200": (r) => r.status === 200 });
      }
    } else if (existing.length > 0) {
      const rDel = http.del(`${BASE_URL}/api/wishlist/items/${existing[0].id}`, null, {
        headers,
        tags: { scenario: "wishlist_remove" },
      });
      wishlistTrend.add(rDel.timings.duration);
      check(rDel, { "wishlist cleanup delete 200": (r) => r.status === 200 });
    }
  });
}

export function runCartFlow(data, customer) {
  const safeProducts = pickSafeProducts(data);
  if (!customer || safeProducts.length === 0) return;
  const headers = jsonHeaders(customer.token);
  const prod = safeProducts[(__VU + __ITER) % safeProducts.length];
  group("scenario_cart", () => {
    const rAdd = http.post(`${BASE_URL}/api/cart/items`, JSON.stringify({ productId: prod.id, quantity: 1 }), {
      headers,
      tags: { scenario: "cart_add" },
    });
    cartTrend.add(rAdd.timings.duration);
    check(rAdd, { "cart add 201": (r) => r.status === 201 });

    const cart = parseData(rAdd);
    const matchedItem = cart && cart.items ? cart.items.find((i) => i.productId === prod.id) : null;
    if (matchedItem && matchedItem.id) {
      const rUpd = http.put(
        `${BASE_URL}/api/cart/items/${matchedItem.id}`,
        JSON.stringify({ quantity: 2 }),
        { headers, tags: { scenario: "cart_update" } }
      );
      cartTrend.add(rUpd.timings.duration);
      check(rUpd, { "cart update 200": (r) => r.status === 200 });

      const rDel = http.del(`${BASE_URL}/api/cart/items/${matchedItem.id}`, null, {
        headers,
        tags: { scenario: "cart_remove" },
      });
      cartTrend.add(rDel.timings.duration);
      check(rDel, { "cart remove 200": (r) => r.status === 200 });
    } else {
      const rGet = http.get(`${BASE_URL}/api/cart`, { headers, tags: { scenario: "cart_get" } });
      cartTrend.add(rGet.timings.duration);
      check(rGet, { "cart get 200": (r) => r.status === 200 });
    }
  });
}

export function runCodCheckoutAndTracking(data, customer) {
  const safeProducts = pickSafeProducts(data);
  if (!customer || !customer.addressId || safeProducts.length === 0) return;
  const headers = jsonHeaders(customer.token);
  const prod = safeProducts[(__VU + __ITER) % safeProducts.length];
  group("scenario_checkout_and_tracking", () => {
    const rAdd = http.post(`${BASE_URL}/api/cart/items`, JSON.stringify({ productId: prod.id, quantity: 1 }), {
      headers,
      tags: { scenario: "checkout_cart_add" },
    });
    checkoutTrend.add(rAdd.timings.duration);
    check(rAdd, { "checkout prep cart add 201": (r) => r.status === 201 });

    const idemKey = `k6-cod-${__VU}-${__ITER}-${Date.now()}`;
    const rCheckout = http.post(
      `${BASE_URL}/api/orders/checkout`,
      JSON.stringify({
        deliveryAddressId: customer.addressId,
        paymentMethod: "COD",
        idempotencyKey: idemKey,
        notes: "k6 COD benchmark order",
      }),
      { headers, tags: { scenario: "cod_checkout" } }
    );
    checkoutTrend.add(rCheckout.timings.duration);
    check(rCheckout, { "cod checkout 201": (r) => r.status === 201 });

    const rOrders = http.get(`${BASE_URL}/api/orders?page=0&size=10`, {
      headers,
      tags: { scenario: "order_history" },
    });
    trackingTrend.add(rOrders.timings.duration);
    check(rOrders, { "orders list 200": (r) => r.status === 200 });

    const order = parseData(rCheckout);
    if (order && order.id) {
      const rDetail = http.get(`${BASE_URL}/api/orders/${order.id}`, {
        headers,
        tags: { scenario: "order_detail" },
      });
      trackingTrend.add(rDetail.timings.duration);
      check(rDetail, { "order detail 200": (r) => r.status === 200 });
    }
    if (customer.seededOrderId) {
      const rTrack = http.get(`${BASE_URL}/api/orders/${customer.seededOrderId}/tracking`, {
        headers,
        tags: { scenario: "order_tracking" },
      });
      trackingTrend.add(rTrack.timings.duration);
      check(rTrack, { "order tracking 200": (r) => r.status === 200 });
    }
  });
}

export function runCustomerAuthCycle() {
  const uniqueSuffix = `${__VU}_${__ITER}_${Date.now() % 10000000}`;
  const email = `k6.reg.${uniqueSuffix}@smartbuy.local`;
  const uniqNum = ((__VU * 1000000) + (__ITER * 1000) + (Date.now() % 997)) % 999999999;
  const phone = String(8000000000 + uniqNum);
  group("scenario_auth_register_login", () => {
    const rReg = registerCustomer(`K6 User ${__VU}`, email, phone, USER_PASSWORD);
    authTrend.add(rReg.timings.duration);
    check(rReg, { "auth register 201": (r) => r.status === 201 });

    if (rReg.status === 201) {
      const t0 = Date.now();
      const sess = loginUser(email, USER_PASSWORD);
      authTrend.add(Date.now() - t0);
      check(sess, { "auth login token issued": (s) => Boolean(s && s.token) });
    }
  });
}

export function runAdminOperations(data) {
  if (!data.adminToken) return;
  const headers = jsonHeaders(data.adminToken);
  const safeProducts = pickSafeProducts(data);
  const catId = data.categories.length > 0 ? data.categories[0].id : 1;
  const brandId = data.brands.length > 0 ? data.brands[0].id : null;

  group("scenario_admin_ops", () => {
    const rDash = http.get(`${BASE_URL}/api/admin/dashboard`, { headers, tags: { scenario: "admin_dashboard" } });
    adminTrend.add(rDash.timings.duration);
    check(rDash, { "admin dashboard 200": (r) => r.status === 200 });

    const rSales = http.get(`${BASE_URL}/api/admin/analytics/sales`, { headers, tags: { scenario: "admin_sales" } });
    adminTrend.add(rSales.timings.duration);
    check(rSales, { "admin sales 200": (r) => r.status === 200 });

    const rRec = http.get(`${BASE_URL}/api/admin/analytics/recommendations`, {
      headers,
      tags: { scenario: "admin_rec_metrics" },
    });
    adminTrend.add(rRec.timings.duration);
    check(rRec, { "admin rec metrics 200": (r) => r.status === 200 });

    const rInv = http.get(`${BASE_URL}/api/admin/inventory?threshold=100&page=0&size=20`, {
      headers,
      tags: { scenario: "admin_inventory" },
    });
    adminTrend.add(rInv.timings.duration);
    check(rInv, { "admin inventory list 200": (r) => r.status === 200 });

    if (safeProducts.length > 0 && (__ITER % 3 === 0)) {
      const sku = `K6TMP-${__VU}-${__ITER}-${Date.now() % 100000}`;
      const rCreate = http.post(
        `${BASE_URL}/api/admin/products`,
        JSON.stringify({
          sku,
          name: `Temp Benchmark Item ${sku}`,
          description: "Admin benchmark test product",
          categoryId: catId,
          brandId,
          price: 199.0,
          discountPercentage: 0,
          initialStock: 100,
          tags: "benchmark,temp",
        }),
        { headers, tags: { scenario: "admin_product_create" } }
      );
      adminTrend.add(rCreate.timings.duration);
      check(rCreate, { "admin product create 201": (r) => r.status === 201 });

      const created = parseData(rCreate);
      if (created && created.id) {
        const rPatch = http.patch(
          `${BASE_URL}/api/admin/inventory/${created.id}`,
          JSON.stringify({ quantityChange: 5, reason: "k6 benchmark restock" }),
          { headers, tags: { scenario: "admin_inventory_patch" } }
        );
        adminTrend.add(rPatch.timings.duration);
        check(rPatch, { "admin inventory patch 200": (r) => r.status === 200 });

        const rArch = http.del(`${BASE_URL}/api/admin/products/${created.id}`, null, {
          headers,
          tags: { scenario: "admin_product_archive" },
        });
        adminTrend.add(rArch.timings.duration);
        check(rArch, { "admin product archive 200": (r) => r.status === 200 });
      }
    }
  });
}

export function executeMixedWorkload(data) {
  const customer =
    data.customers && data.customers.length > 0
      ? data.customers[(__VU - 1) % data.customers.length]
      : null;

  // Deterministic realistic e-commerce traffic distribution across VUs & iterations
  const slot = (__ITER * 7 + __VU) % 100;
  const allowExclusiveWrite = __VU <= (data.customers ? data.customers.length : 0);

  if (slot < 20) {
    runBrowseAndCatalog(data);
    runFrontendStatic();
  } else if (slot < 38) {
    runSearchAndFilter(data, customer);
  } else if (slot < 54) {
    runProductDetails(data, customer);
  } else if (slot < 72) {
    runAiRecommendations(data, customer);
  } else if (slot < 78) {
    runWishlistFlow(data, customer);
  } else if (slot < 84) {
    if (allowExclusiveWrite) {
      runCartFlow(data, customer);
    } else {
      runBrowseAndCatalog(data);
    }
  } else if (slot < 91) {
    if (allowExclusiveWrite) {
      runCodCheckoutAndTracking(data, customer);
    } else if (customer && customer.seededOrderId) {
      group("scenario_tracking_readonly", () => {
        const rTrack = http.get(`${BASE_URL}/api/orders/${customer.seededOrderId}/tracking`, {
          headers: jsonHeaders(customer.token),
        });
        trackingTrend.add(rTrack.timings.duration);
        check(rTrack, { "order tracking 200": (r) => r.status === 200 });
      });
    }
  } else if (slot < 95) {
    runCustomerAuthCycle();
  } else {
    runAdminOperations(data);
  }
}
