import http from "k6/http";
import { check } from "k6";

export const BASE_URL = (__ENV.BASE_URL || "http://frontend:8080").replace(/\/+$/, "");
export const ADMIN_EMAIL = __ENV.PERF_ADMIN_EMAIL || "perf-admin@smartbuy.local";
export const ADMIN_PASSWORD = __ENV.PERF_ADMIN_PASSWORD || "PerfAdmin123!";
export const USER_PASSWORD = __ENV.PERF_USER_PASSWORD || "PerfCustomer123!";
export const POOL_SIZE = parseInt(__ENV.PERF_POOL_SIZE || "50", 10);
export const CUSTOMER_PREFIX = __ENV.PERF_CUSTOMER_PREFIX || "perf.customer.";
export const CUSTOMER_DOMAIN = __ENV.PERF_CUSTOMER_DOMAIN || "smartbuy.local";

export const TREND_STATS = ["avg", "min", "med", "p(90)", "p(95)", "p(99)", "max", "count"];

export function jsonHeaders(token, extra = {}) {
  const headers = {
    "Content-Type": "application/json",
    "Accept": "application/json",
    "Accept-Encoding": "gzip, deflate",
    ...extra,
  };
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }
  return headers;
}

export function loginUser(email, password) {
  const res = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ email, password }),
    { headers: jsonHeaders(null), tags: { endpoint: "auth_login" } }
  );
  if (res.status !== 200) {
    return null;
  }
  try {
    const body = res.json();
    return body && body.token ? body : null;
  } catch (_) {
    return null;
  }
}

export function registerCustomer(fullName, email, phoneNumber, password) {
  const res = http.post(
    `${BASE_URL}/api/auth/register`,
    JSON.stringify({ fullName, email, phoneNumber, password }),
    { headers: jsonHeaders(null), tags: { endpoint: "auth_register" } }
  );
  return res;
}

export function parseData(res) {
  try {
    const body = res.json();
    if (!body) return null;
    return body.data !== undefined ? body.data : body;
  } catch (_) {
    return null;
  }
}

export function pooledEmail(index) {
  return `${CUSTOMER_PREFIX}${index}@${CUSTOMER_DOMAIN}`;
}

export function pooledPhone(index) {
  return String(7000000000 + index);
}

export function loadPoolSessions() {
  const admin = loginUser(ADMIN_EMAIL, ADMIN_PASSWORD);
  check(admin, { "admin session initialized": (s) => Boolean(s && s.token) });

  const customers = [];
  for (let i = 0; i < POOL_SIZE; i++) {
    const email = pooledEmail(i);
    const session = loginUser(email, USER_PASSWORD);
    if (!session || !session.token) {
      continue;
    }
    const addrRes = http.get(`${BASE_URL}/api/customers/me/addresses`, {
      headers: jsonHeaders(session.token),
      tags: { endpoint: "setup_addresses" },
    });
    const addresses = addrRes.status === 200 ? parseData(addrRes) || [] : [];
    const addressId = addresses.length > 0 ? addresses[0].id : null;
    const ordersRes = http.get(`${BASE_URL}/api/orders?page=0&size=5`, {
      headers: jsonHeaders(session.token),
      tags: { endpoint: "setup_orders" },
    });
    const orderPage = ordersRes.status === 200 ? parseData(ordersRes) : null;
    const seededOrderId =
      orderPage && orderPage.content && orderPage.content.length > 0
        ? orderPage.content[0].id
        : null;

    customers.push({
      email,
      token: session.token,
      userId: session.userId,
      addressId,
      seededOrderId,
    });
  }

  const prodRes = http.get(`${BASE_URL}/api/products?page=0&size=50`, {
    headers: jsonHeaders(null),
    tags: { endpoint: "setup_products" },
  });
  const prodPage = prodRes.status === 200 ? parseData(prodRes) : null;
  const products = (prodPage && prodPage.content) ? prodPage.content : [];

  const catRes = http.get(`${BASE_URL}/api/categories`, {
    headers: jsonHeaders(null),
    tags: { endpoint: "setup_categories" },
  });
  const categories = catRes.status === 200 ? parseData(catRes) || [] : [];

  const brandRes = http.get(`${BASE_URL}/api/brands`, {
    headers: jsonHeaders(null),
    tags: { endpoint: "setup_brands" },
  });
  const brands = brandRes.status === 200 ? parseData(brandRes) || [] : [];

  return {
    adminToken: admin ? admin.token : null,
    customers,
    products,
    categories,
    brands,
  };
}
