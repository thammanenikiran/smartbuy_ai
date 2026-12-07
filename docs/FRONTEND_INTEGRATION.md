# SmartBuy AI — Frontend Integration Guide

## 1. Overview & Setup

This guide provides clean, production-ready vanilla JavaScript (`fetch`) code snippets for integrating your HTML/CSS/JavaScript frontend with the SmartBuy AI backend (`http://localhost:8080`).

---

## 2. API Client Helper with Token Refresh

Create an `api.js` module that automatically attaches the access token and handles transparent refresh upon `401 Unauthorized`.

```javascript
// api.js
const API_BASE = 'http://localhost:8080/api';

export function getAccessToken() {
  return localStorage.getItem('smartbuy_access_token');
}

export function getRefreshToken() {
  return localStorage.getItem('smartbuy_refresh_token');
}

export function saveTokens(accessToken, refreshToken) {
  if (accessToken) localStorage.setItem('smartbuy_access_token', accessToken);
  if (refreshToken) localStorage.setItem('smartbuy_refresh_token', refreshToken);
}

export function clearTokens() {
  localStorage.removeItem('smartbuy_access_token');
  localStorage.removeItem('smartbuy_refresh_token');
}

export async function apiFetch(endpoint, options = {}) {
  const headers = {
    'Content-Type': 'application/json',
    ...(options.headers || {})
  };

  const token = getAccessToken();
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  let response = await fetch(`${API_BASE}${endpoint}`, {
    ...options,
    headers
  });

  // Handle Token Expiry & Silent Refresh
  if (response.status === 401 && getRefreshToken() && !options._retry) {
    options._retry = true;
    const refreshed = await refreshAccessToken();
    if (refreshed) {
      headers['Authorization'] = `Bearer ${getAccessToken()}`;
      return fetch(`${API_BASE}${endpoint}`, { ...options, headers });
    } else {
      clearTokens();
      window.location.href = '/login.html';
      return response;
    }
  }

  return response;
}

async function refreshAccessToken() {
  const refreshToken = getRefreshToken();
  if (!refreshToken) return false;

  try {
    const res = await fetch(`${API_BASE}/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken })
    });

    if (res.ok) {
      const data = await res.json();
      saveTokens(data.accessToken, data.refreshToken);
      return true;
    }
  } catch (err) {
    console.error('Refresh token request failed', err);
  }
  return false;
}
```

---

## 3. Customer Authentication Flow

### 3.1. Registration & Login Example

```javascript
// Register new customer
async function registerUser(email, password, firstName, lastName, phone) {
  const response = await fetch(`${API_BASE}/auth/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, firstName, lastName, phoneNumber: phone })
  });
  return response.json();
}

// Development activation
async function devActivateAccount(email) {
  const response = await fetch(`${API_BASE}/auth/dev/activate?email=${encodeURIComponent(email)}`, {
    method: 'POST'
  });
  return response.json();
}

// Login
async function loginUser(email, password) {
  const response = await fetch(`${API_BASE}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password })
  });

  if (response.ok) {
    const data = await response.json();
    saveTokens(data.accessToken, data.refreshToken);
    return data;
  } else {
    const error = await response.json();
    throw new Error(error.message || 'Login failed');
  }
}
```

---

## 4. Product Catalog & Recommendations

```javascript
// Load catalog with pagination & filters
async function loadProducts(page = 0, size = 12, query = '', categoryId = null, sortBy = 'popular') {
  let url = `/products?page=${page}&size=${size}&sortBy=${sortBy}`;
  if (query) url += `&query=${encodeURIComponent(query)}`;
  if (categoryId) url += `&categoryId=${categoryId}`;

  const res = await apiFetch(url);
  return res.json();
}

// Fetch personalized recommendations
async function loadPersonalizedRecommendations(limit = 8) {
  const res = await apiFetch(`/recommendations/personalized?limit=${limit}`);
  return res.json();
}

// Track product view interaction signal
async function trackProductView(productId) {
  if (!getAccessToken()) return; // Anonymous views handled if desired
  await apiFetch('/interactions', {
    method: 'POST',
    body: JSON.stringify({ productId, interactionType: 'VIEW' })
  });
}
```

---

## 5. Shopping Cart & Checkout

```javascript
// Add to Cart
async function addToCart(productId, quantity = 1) {
  const res = await apiFetch('/cart/items', {
    method: 'POST',
    body: JSON.stringify({ productId, quantity })
  });
  return res.json();
}

// Place Order
async function checkoutOrder(deliveryAddressId, paymentMethod = 'CASH_ON_DELIVERY') {
  // Idempotency key prevents duplicate charges on double-click
  const idempotencyKey = crypto.randomUUID();

  const res = await apiFetch('/orders/checkout', {
    method: 'POST',
    headers: {
      'X-Idempotency-Key': idempotencyKey
    },
    body: JSON.stringify({
      deliveryAddressId,
      paymentMethod,
      notes: 'Customer web checkout'
    })
  });

  return res.json();
}
```

---

## 6. Live Delivery Tracking & Chatbot

```javascript
// Track Order Shipment
async function trackShipment(orderId) {
  const res = await apiFetch(`/delivery/customer/track/${orderId}`);
  return res.json();
}

// Chatbot conversation exchange
let currentChatSessionId = localStorage.getItem('smartbuy_chat_session') || crypto.randomUUID();
localStorage.setItem('smartbuy_chat_session', currentChatSessionId);

async function sendChatMessage(userText) {
  const res = await apiFetch('/chatbot/message', {
    method: 'POST',
    body: JSON.stringify({
      sessionId: currentChatSessionId,
      message: userText
    })
  });
  return res.json();
}
```
