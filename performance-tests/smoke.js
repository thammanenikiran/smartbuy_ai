import http from "k6/http";
import { check, group, sleep } from "k6";
import {
  BASE_URL,
  TREND_STATS,
  jsonHeaders,
  loadPoolSessions,
  parseData,
} from "./lib/config.js";
import { pickSafeProducts } from "./lib/scenarios.js";

export const options = {
  vus: parseInt(__ENV.SMOKE_VUS || "3", 10),
  duration: __ENV.SMOKE_DURATION || "20s",
  summaryTrendStats: TREND_STATS,
  thresholds: {
    http_req_failed: ["rate<0.02"],
    http_req_duration: ["p(95)<1500"],
  },
};

export function setup() {
  return loadPoolSessions();
}

export default function (data) {
  const safeProducts = pickSafeProducts(data);
  const customer = data.customers[(__VU - 1) % data.customers.length];
  const product = safeProducts[(__VU + __ITER) % safeProducts.length];
  const headers = jsonHeaders(customer.token);

  group("smoke_catalog_and_details", () => {
    const resList = http.get(`${BASE_URL}/api/products?page=0&size=20`, { headers: jsonHeaders(null) });
    check(resList, { "catalog list 200": (r) => r.status === 200 });

    const resSearch = http.get(`${BASE_URL}/api/products/search?query=Laptop`, { headers });
    check(resSearch, { "catalog search 200": (r) => r.status === 200 });

    const resDetail = http.get(`${BASE_URL}/api/products/${product.id}`, { headers });
    check(resDetail, { "product detail 200": (r) => r.status === 200 });
  });

  group("smoke_ai_recommendations", () => {
    const resRec = http.get(`${BASE_URL}/api/recommendations/personalized?limit=8`, { headers });
    check(resRec, { "personalized rec 200": (r) => r.status === 200 });

    const resTrend = http.get(`${BASE_URL}/api/recommendations/trending?limit=6`, { headers: jsonHeaders(null) });
    check(resTrend, { "trending rec 200": (r) => r.status === 200 });
  });

  group("smoke_cart_wishlist_order", () => {
    const resCartAdd = http.post(
      `${BASE_URL}/api/cart/items`,
      JSON.stringify({ productId: product.id, quantity: 1 }),
      { headers }
    );
    check(resCartAdd, { "cart add 201": (r) => r.status === 201 });

    const resCheckout = http.post(
      `${BASE_URL}/api/orders/checkout`,
      JSON.stringify({
        deliveryAddressId: customer.addressId,
        paymentMethod: "COD",
        idempotencyKey: `smoke-${__VU}-${__ITER}-${Date.now()}`,
      }),
      { headers }
    );
    check(resCheckout, { "cod checkout 201": (r) => r.status === 201 });

    const order = parseData(resCheckout);
    if (order && order.id) {
      const resOrder = http.get(`${BASE_URL}/api/orders/${order.id}`, { headers });
      check(resOrder, { "order tracking get 200": (r) => r.status === 200 });
    }
  });

  group("smoke_admin_endpoints", () => {
    const resDash = http.get(`${BASE_URL}/api/admin/dashboard`, { headers: jsonHeaders(data.adminToken) });
    check(resDash, { "admin dashboard 200": (r) => r.status === 200 });
  });

  sleep(0.5);
}
