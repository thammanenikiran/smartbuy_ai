const fs = require("fs");
const path = require("path");

const RUNTIME_FILE = path.join(__dirname, "..", ".runtime.json");

function getRuntime() {
  return JSON.parse(fs.readFileSync(RUNTIME_FILE, "utf8"));
}

async function setupContextWithAudit(browser, viewport = { width: 1280, height: 800 }, options = {}) {
  const rt = getRuntime();
  const ctx = await browser.newContext({ viewport });
  await ctx.addInitScript((apiBase) => {
    window.localStorage.setItem("smartbuy_api_base_url", apiBase);
  }, rt.apiBase);

  const page = await ctx.newPage();
  const audit = {
    pageErrors: [],
    consoleErrors: [],
    failedRequests: [],
    allowExpectedStatus: options.allowExpectedStatus || false
  };

  page.on("pageerror", (err) => {
    audit.pageErrors.push({ url: page.url(), message: err.message });
  });

  page.on("console", (msg) => {
    if (msg.type() === "error") {
      const text = msg.text();
      if (audit.allowExpectedStatus && /400|401|403|404|409|429/.test(text)) return;
      audit.consoleErrors.push({ url: page.url(), text });
    }
  });

  page.on("response", (res) => {
    const status = res.status();
    if (status >= 400) {
      if (audit.allowExpectedStatus) return;
      audit.failedRequests.push({ url: res.url(), status, pageUrl: page.url() });
    }
  });

  return { ctx, page, audit, rt };
}

async function apiJson(endpoint, { method = "GET", token = null, body = null, headers = {} } = {}) {
  const rt = getRuntime();
  const reqHeaders = { Accept: "application/json", ...headers };
  if (token) reqHeaders.Authorization = `Bearer ${token}`;
  if (body !== null && method !== "GET" && method !== "HEAD") {
    reqHeaders["Content-Type"] = "application/json";
  }

  const res = await fetch(`${rt.apiBase}${endpoint}`, {
    method,
    headers: reqHeaders,
    body: body !== null ? JSON.stringify(body) : undefined
  });

  const text = await res.text();
  let json = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = text;
  }
  return { status: res.status, ok: res.ok, json };
}

function assertCleanAudit(audit) {
  if (audit.pageErrors.length > 0) {
    throw new Error(`Uncaught JS pageErrors: ${JSON.stringify(audit.pageErrors)}`);
  }
  if (audit.consoleErrors.length > 0) {
    throw new Error(`Console errors: ${JSON.stringify(audit.consoleErrors)}`);
  }
  if (audit.failedRequests.length > 0) {
    throw new Error(`Failed HTTP requests: ${JSON.stringify(audit.failedRequests)}`);
  }
}

module.exports = {
  getRuntime,
  setupContextWithAudit,
  apiJson,
  assertCleanAudit
};
