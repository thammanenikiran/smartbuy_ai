#!/usr/bin/env node
/**
 * SmartBuy AI — Idempotent Admin Catalogue Automation Importer
 *
 * Authenticates via existing admin credentials from environment variables (or .env fallback),
 * ensures Categories, Subcategories, Brands, validated uploaded images, and draft/inactive Products
 * through Spring Boot REST APIs while strictly preventing duplicate categories, brands, SKUs, and files.
 *
 * Usage:
 *   node scripts/import-catalog.mjs --input catalog-import/catalog-manifest.json [--dry-run] [--resume]
 */

import fs from "node:fs";
import path from "node:path";

const args = process.argv.slice(2);
function getArg(flag, fallback = null) {
  const idx = args.indexOf(flag);
  if (idx !== -1 && idx + 1 < args.length) return args[idx + 1];
  return fallback;
}
const hasFlag = (flag) => args.includes(flag);

const INPUT_FILE = getArg("--input", "catalog-import/catalog-manifest.json");
const BASE_URL = (getArg("--base-url") || process.env.SMARTBUY_BASE_URL || "http://localhost").replace(/\/+$/, "");
const DRY_RUN = hasFlag("--dry-run");
const RESUME = hasFlag("--resume");
const STATE_FILE = getArg("--state", "catalog-import/import-state.json");
const SUMMARY_FILE = getArg("--summary", "catalog-import/last-import-summary.json");

function readDotEnv(filePath = ".env") {
  const map = {};
  if (!fs.existsSync(filePath)) return map;
  const lines = fs.readFileSync(filePath, "utf8").split(/\r?\n/);
  for (const line of lines) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#")) continue;
    const eqIdx = trimmed.indexOf("=");
    if (eqIdx <= 0) continue;
    const k = trimmed.slice(0, eqIdx).trim();
    const v = trimmed.slice(eqIdx + 1).trim();
    map[k] = v;
  }
  return map;
}

const dotEnv = readDotEnv();
const ADMIN_EMAIL = process.env.SMARTBUY_ADMIN_EMAIL || process.env.ADMIN_BOOTSTRAP_EMAIL || dotEnv.ADMIN_BOOTSTRAP_EMAIL;
const ADMIN_PASSWORD = process.env.SMARTBUY_ADMIN_PASSWORD || process.env.ADMIN_BOOTSTRAP_PASSWORD || dotEnv.ADMIN_BOOTSTRAP_PASSWORD;

if (!ADMIN_EMAIL || !ADMIN_PASSWORD) {
  console.error("ERROR: Set SMARTBUY_ADMIN_EMAIL and SMARTBUY_ADMIN_PASSWORD (or configure ADMIN_BOOTSTRAP_* in .env).");
  process.exit(1);
}

const slugify = (s) =>
  String(s || "")
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9\s-]/g, "")
    .replace(/\s+/g, "-");

const unwrap = (json) => (json && typeof json === "object" && "data" in json ? json.data : json);

async function apiFetch(endpoint, opts = {}, retries = 2) {
  let attempt = 0;
  while (true) {
    attempt++;
    try {
      const res = await fetch(`${BASE_URL}${endpoint}`, opts);
      const text = await res.text();
      let json = null;
      try {
        json = text ? JSON.parse(text) : null;
      } catch {
        json = null;
      }
      if (res.status >= 500 && attempt <= retries) {
        await new Promise((r) => setTimeout(r, 400 * attempt));
        continue;
      }
      return { ok: res.ok, status: res.status, json, rawText: text };
    } catch (err) {
      if (attempt <= retries) {
        await new Promise((r) => setTimeout(r, 500 * attempt));
        continue;
      }
      throw err;
    }
  }
}

async function downloadAndValidateImage(url) {
  let attempt = 0;
  while (attempt < 3) {
    attempt++;
    try {
      const res = await fetch(url, {
        headers: {
          "User-Agent": "SmartBuyCatalogBot/1.0 (https://smartbuy.local)",
          Accept: "image/webp,image/png,image/jpeg,*/*",
        },
        redirect: "follow",
        signal: AbortSignal.timeout(15000),
      });
      if (res.status === 429 || res.status >= 500) {
        await new Promise((r) => setTimeout(r, 700 * attempt));
        continue;
      }
      if (!res.ok) {
        return { ok: false, error: `HTTP ${res.status} fetching image` };
      }
      const ct = (res.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
      if (!/^image\/(jpeg|jpg|png|webp)$/.test(ct)) {
        return { ok: false, error: `Disallowed content-type: ${ct || "none"}` };
      }
      const ab = await res.arrayBuffer();
      const buf = Buffer.from(ab);
      if (buf.length < 1024 || buf.length > 5 * 1024 * 1024) {
        return { ok: false, error: `Invalid image size: ${buf.length} bytes` };
      }
      const ext = ct === "image/png" ? "png" : ct === "image/webp" ? "webp" : "jpg";
      return { ok: true, buffer: buf, contentType: ct, ext };
    } catch (err) {
      if (attempt >= 3) {
        return { ok: false, error: err.message };
      }
      await new Promise((r) => setTimeout(r, 600 * attempt));
    }
  }
  return { ok: false, error: "Exhausted image download retries" };
}

async function uploadImageToBackend(token, downloaded, filenameHint) {
  const form = new FormData();
  const blob = new Blob([downloaded.buffer], { type: downloaded.contentType });
  form.append("file", blob, `${filenameHint}.${downloaded.ext}`);

  const res = await fetch(`${BASE_URL}/api/admin/images/upload`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}` },
    body: form,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || json.success === false) {
    return { ok: false, error: json.message || `Upload HTTP ${res.status}` };
  }
  const data = unwrap(json);
  const checkRes = await fetch(`${BASE_URL}${data.url}`);
  const checkCt = (checkRes.headers.get("content-type") || "").toLowerCase();
  if (!checkRes.ok || !checkCt.startsWith("image/")) {
    return { ok: false, error: `Uploaded image verification failed: HTTP ${checkRes.status} (${checkCt})` };
  }
  return { ok: true, ...data };
}

async function fetchAllAdminProducts(token) {
  const all = [];
  let page = 0;
  let totalPages = 1;
  while (page < totalPages) {
    const res = await apiFetch(`/api/admin/products?page=${page}&size=100`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!res.ok) {
      throw new Error(`Failed loading admin products page ${page}: HTTP ${res.status}`);
    }
    const pageData = unwrap(res.json);
    const items = Array.isArray(pageData?.content) ? pageData.content : [];
    all.push(...items);
    totalPages = Number(pageData?.totalPages || 1);
    page++;
  }
  return all;
}

async function main() {
  if (!fs.existsSync(INPUT_FILE)) {
    throw new Error(`Manifest not found: ${INPUT_FILE}`);
  }
  const manifest = JSON.parse(fs.readFileSync(INPUT_FILE, "utf8"));
  const state = RESUME && fs.existsSync(STATE_FILE)
    ? JSON.parse(fs.readFileSync(STATE_FILE, "utf8"))
    : { completedSkus: [], failedSkus: {} };

  const loginRes = await apiFetch("/api/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: ADMIN_EMAIL, password: ADMIN_PASSWORD }),
  });
  if (!loginRes.ok || !loginRes.json?.token) {
    throw new Error(`Admin authentication failed (HTTP ${loginRes.status})`);
  }
  const token = loginRes.json.token;
  const authHeaders = {
    "Content-Type": "application/json",
    Authorization: `Bearer ${token}`,
  };

  const report = {
    startedAt: new Date().toISOString(),
    baseUrl: BASE_URL,
    dryRun: DRY_RUN,
    requestedTotal: manifest.targetTotalRequested || (manifest.products || []).length,
    categoriesCreated: [],
    categoriesReused: [],
    categoriesUpdated: [],
    brandsCreated: [],
    brandsReused: [],
    imagesUploaded: [],
    productsCreated: [],
    skippedDuplicates: [],
    failedImports: [],
    incompleteQuotas: manifest.incompleteQuotas || [],
  };

  // 1. Sync Categories & Subcategories (parents first, then children)
  const existingCatsRes = await apiFetch("/api/categories");
  const existingCats = unwrap(existingCatsRes.json) || [];
  const catBySlug = new Map();
  const catByNameLower = new Map();
  for (const c of existingCats) {
    catBySlug.set(c.slug, c);
    catByNameLower.set(c.name.trim().toLowerCase(), c);
  }

  const orderedCats = [
    ...(manifest.categories || []).filter((c) => !c.parent),
    ...(manifest.categories || []).filter((c) => c.parent),
  ];

  for (const cSpec of orderedCats) {
    const cSlug = slugify(cSpec.name);
    const parentObj = cSpec.parent
      ? catByNameLower.get(cSpec.parent.trim().toLowerCase()) || catBySlug.get(slugify(cSpec.parent))
      : null;

    let uploadedCatImage = null;
    if (!DRY_RUN && cSpec.sourceImageUrl) {
      const existing = catBySlug.get(cSlug) || catByNameLower.get(cSpec.name.trim().toLowerCase());
      if (!existing || !existing.imageUrl) {
        const dl = await downloadAndValidateImage(cSpec.sourceImageUrl);
        if (dl.ok) {
          const up = await uploadImageToBackend(token, dl, `cat-${cSlug}`);
          if (up.ok) {
            uploadedCatImage = up.url;
            report.imagesUploaded.push({
              target: `category:${cSpec.name}`,
              url: up.url,
              sourceUrl: cSpec.sourceImageUrl,
              license: cSpec.imageLicense || "Permitted",
              sizeBytes: up.sizeBytes,
            });
          }
        }
      }
    }

    const existing = catBySlug.get(cSlug) || catByNameLower.get(cSpec.name.trim().toLowerCase());
    if (existing) {
      report.categoriesReused.push(existing.name);
      const needsParent = parentObj && !existing.parentCategoryId;
      const needsImage = uploadedCatImage && !existing.imageUrl;
      if (!DRY_RUN && (needsParent || needsImage)) {
        const updRes = await apiFetch(`/api/admin/categories/${existing.id}`, {
          method: "PUT",
          headers: authHeaders,
          body: JSON.stringify({
            name: existing.name,
            description: existing.description || cSpec.description,
            parentCategoryId: parentObj ? parentObj.id : existing.parentCategoryId,
            imageUrl: uploadedCatImage || existing.imageUrl || null,
          }),
        });
        if (updRes.ok) {
          const updated = unwrap(updRes.json);
          catBySlug.set(updated.slug, updated);
          catByNameLower.set(updated.name.trim().toLowerCase(), updated);
          report.categoriesUpdated.push(updated.name);
        }
      }
      continue;
    }

    if (DRY_RUN) {
      const sim = { id: -(catBySlug.size + 1), name: cSpec.name, slug: cSlug, parentCategoryId: parentObj?.id || null };
      catBySlug.set(cSlug, sim);
      catByNameLower.set(cSpec.name.trim().toLowerCase(), sim);
      report.categoriesCreated.push(cSpec.name);
      continue;
    }

    const createRes = await apiFetch("/api/admin/categories", {
      method: "POST",
      headers: authHeaders,
      body: JSON.stringify({
        name: cSpec.name,
        description: cSpec.description,
        parentCategoryId: parentObj ? parentObj.id : null,
        imageUrl: uploadedCatImage,
      }),
    });
    if (createRes.ok) {
      const created = unwrap(createRes.json);
      catBySlug.set(created.slug, created);
      catByNameLower.set(created.name.trim().toLowerCase(), created);
      report.categoriesCreated.push(created.name);
    } else {
      throw new Error(`Failed creating category '${cSpec.name}': HTTP ${createRes.status} ${createRes.rawText}`);
    }
  }

  // 2. Sync Brands without duplicates
  const existingBrandsRes = await apiFetch("/api/brands");
  const existingBrands = unwrap(existingBrandsRes.json) || [];
  const brandBySlug = new Map();
  const brandByNameLower = new Map();
  for (const b of existingBrands) {
    brandBySlug.set(b.slug, b);
    brandByNameLower.set(b.name.trim().toLowerCase(), b);
  }

  for (const bSpec of manifest.brands || []) {
    const bSlug = slugify(bSpec.name);
    const existing = brandBySlug.get(bSlug) || brandByNameLower.get(bSpec.name.trim().toLowerCase());
    if (existing) {
      report.brandsReused.push(existing.name);
      continue;
    }
    if (DRY_RUN) {
      const sim = { id: -(brandBySlug.size + 1), name: bSpec.name, slug: bSlug };
      brandBySlug.set(bSlug, sim);
      brandByNameLower.set(bSpec.name.trim().toLowerCase(), sim);
      report.brandsCreated.push(bSpec.name);
      continue;
    }
    const createRes = await apiFetch("/api/admin/brands", {
      method: "POST",
      headers: authHeaders,
      body: JSON.stringify({
        name: bSpec.name,
        description: bSpec.description,
        logoUrl: bSpec.logoUrl || null,
        website: bSpec.website || null,
      }),
    });
    if (createRes.ok) {
      const created = unwrap(createRes.json);
      brandBySlug.set(created.slug, created);
      brandByNameLower.set(created.name.trim().toLowerCase(), created);
      report.brandsCreated.push(created.name);
    } else {
      throw new Error(`Failed creating brand '${bSpec.name}': HTTP ${createRes.status} ${createRes.rawText}`);
    }
  }

  // 3. Load existing products (active + draft/inactive) for strict duplicate prevention
  const existingProducts = await fetchAllAdminProducts(token);
  const existingSkus = new Set(existingProducts.map((p) => String(p.sku || "").trim().toUpperCase()));
  const existingNameBrand = new Set(
    existingProducts.map((p) => `${String(p.name || "").trim().toLowerCase()}::${p.brandId || 0}`)
  );

  // 4. Import verified products with authorized downloaded images & draft (active=false, stock=0) safety
  for (const item of manifest.products || []) {
    const sku = String(item.sku || "").trim().toUpperCase();
    const cat = catByNameLower.get(String(item.category || "").trim().toLowerCase()) || catBySlug.get(slugify(item.category));
    const brand = item.brand
      ? brandByNameLower.get(String(item.brand).trim().toLowerCase()) || brandBySlug.get(slugify(item.brand))
      : null;

    if (!cat) {
      report.failedImports.push({ sku, name: item.name, reason: `Missing category: ${item.category}` });
      continue;
    }
    if (RESUME && state.completedSkus.includes(sku)) {
      report.skippedDuplicates.push({ sku, name: item.name, reason: "Resumed (already in import-state)" });
      continue;
    }
    if (existingSkus.has(sku) || existingNameBrand.has(`${item.name.trim().toLowerCase()}::${brand?.id || 0}`)) {
      report.skippedDuplicates.push({ sku, name: item.name, reason: "Duplicate SKU or Name+Brand exists in MySQL" });
      if (!state.completedSkus.includes(sku)) state.completedSkus.push(sku);
      continue;
    }

    if (!Array.isArray(item.sourceImageUrls) || item.sourceImageUrls.length === 0) {
      report.failedImports.push({ sku, name: item.name, reason: "Incomplete: no authorized product image URL" });
      continue;
    }

    const uploadedUrls = [];
    if (!DRY_RUN) {
      for (let idx = 0; idx < item.sourceImageUrls.length; idx++) {
        const srcUrl = item.sourceImageUrls[idx];
        const dl = await downloadAndValidateImage(srcUrl);
        if (!dl.ok) {
          console.warn(`Image download failed for ${sku}[${idx}]: ${dl.error}`);
          continue;
        }
        const up = await uploadImageToBackend(token, dl, `${sku.toLowerCase()}-${idx}`);
        if (!up.ok) {
          console.warn(`Image upload failed for ${sku}[${idx}]: ${up.error}`);
          continue;
        }
        uploadedUrls.push(up.url);
        report.imagesUploaded.push({
          target: `product:${sku}`,
          url: up.url,
          sourceUrl: item.sourceUrl,
          license: item.imageLicense || "Permitted",
          contentType: up.contentType,
          sizeBytes: up.sizeBytes,
        });
      }
      if (uploadedUrls.length === 0) {
        state.failedSkus[sku] = "No valid product image downloaded/uploaded";
        report.failedImports.push({ sku, name: item.name, reason: "Image download/upload validation failed" });
        continue;
      }
    }

    const attributesObj = {
      ...(item.specs || {}),
      availableColors: item.availableColors || [],
      availableSizes: item.availableSizes || [],
      referencePriceInr: item.referencePriceInr,
      sourceUrl: item.sourceUrl,
      imageLicense: item.imageLicense,
      retrievalDate: item.retrievalDate || manifest.retrievalDate,
      approvalStatus: "PENDING_ADMIN_APPROVAL",
    };

    const payload = {
      sku,
      name: item.name,
      description: `${item.shortDescription} ${item.description}`.trim(),
      categoryId: cat.id,
      brandId: brand ? brand.id : null,
      price: Number(item.referencePriceInr),
      discountPercentage: 0,
      initialStock: 0,
      active: false,
      tags: item.tags || "",
      attributesJson: JSON.stringify(attributesObj),
      imageUrls: uploadedUrls,
    };

    if (DRY_RUN) {
      report.productsCreated.push({ sku, name: item.name, category: cat.name, brand: brand?.name, dryRun: true });
      continue;
    }

    const prodRes = await apiFetch("/api/admin/products", {
      method: "POST",
      headers: authHeaders,
      body: JSON.stringify(payload),
    });
    if (prodRes.ok) {
      const created = unwrap(prodRes.json);
      existingSkus.add(sku);
      existingNameBrand.add(`${item.name.trim().toLowerCase()}::${brand?.id || 0}`);
      state.completedSkus.push(sku);
      delete state.failedSkus[sku];
      fs.mkdirSync(path.dirname(STATE_FILE), { recursive: true });
      fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2));
      console.log(`IMPORTED ${sku} -> id=${created.id}`);
      report.productsCreated.push({
        id: created.id,
        sku: created.sku,
        name: created.name,
        category: created.categoryName,
        brand: created.brandName,
        referencePriceInr: created.price,
        active: created.active,
        stockQuantity: created.stockQuantity,
        imageUrls: created.imageUrls,
      });
    } else if (prodRes.status === 409) {
      report.skippedDuplicates.push({ sku, name: item.name, reason: prodRes.json?.message || "HTTP 409 Duplicate" });
    } else {
      state.failedSkus[sku] = prodRes.json?.message || `HTTP ${prodRes.status}`;
      report.failedImports.push({ sku, name: item.name, reason: prodRes.json?.message || `HTTP ${prodRes.status}` });
    }
  }

  // 5. Post-import DB verification via admin API
  const postProducts = DRY_RUN ? existingProducts : await fetchAllAdminProducts(token);
  report.finishedAt = new Date().toISOString();
  report.totalProductsInCatalogAfter = postProducts.length;
  report.totalActiveSellable = postProducts.filter((p) => p.active && p.availableStock > 0).length;
  report.totalDraftPendingApproval = postProducts.filter((p) => !p.active).length;

  fs.mkdirSync(path.dirname(STATE_FILE), { recursive: true });
  fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2));
  fs.writeFileSync(SUMMARY_FILE, JSON.stringify(report, null, 2));

  console.log(
    JSON.stringify(
      {
        status: "IMPORT_RUN_COMPLETE",
        dryRun: DRY_RUN,
        categoriesCreated: report.categoriesCreated.length,
        categoriesReused: report.categoriesReused.length,
        brandsCreated: report.brandsCreated.length,
        brandsReused: report.brandsReused.length,
        imagesUploaded: report.imagesUploaded.length,
        productsCreated: report.productsCreated.length,
        skippedDuplicates: report.skippedDuplicates.length,
        failedImports: report.failedImports.length,
        totalCatalogProducts: report.totalProductsInCatalogAfter,
        totalDraftPendingApproval: report.totalDraftPendingApproval,
        totalActiveSellable: report.totalActiveSellable,
      },
      null,
      2
    )
  );
}

main().catch((err) => {
  console.error("FATAL:", err.message);
  process.exit(1);
});
