#!/usr/bin/env node
/**
 * SmartBuy AI — Zero-dependency Frontend HTML, CSS & JavaScript Validator
 * Runs in CI and locally to catch syntax errors, broken asset links,
 * missing semantic structure, and accidental dev-activation leftovers.
 */
const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");

const REPO_ROOT = path.resolve(__dirname, "..");
const FRONTEND_DIR = fs.existsSync(path.join(REPO_ROOT, "frontend"))
  ? path.join(REPO_ROOT, "frontend")
  : "C:\\Users\\kk139\\Smartbuy_frontend";

function walk(dir, extFilter) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      out.push(...walk(full, extFilter));
    } else if (extFilter.includes(path.extname(entry.name).toLowerCase())) {
      out.push(full);
    }
  }
  return out;
}

const errors = [];
const jsFiles = walk(FRONTEND_DIR, [".js"]);
const cssFiles = walk(FRONTEND_DIR, [".css"]);
const htmlFiles = walk(FRONTEND_DIR, [".html"]);

// 1. Validate all JS files with Node V8 syntax check & scan for dev-activation regressions
for (const file of jsFiles) {
  try {
    execFileSync(process.execPath, ["--check", file], { stdio: "pipe" });
  } catch (err) {
    errors.push(`JS syntax error in ${path.relative(FRONTEND_DIR, file)}: ${err.stderr?.toString() || err.message}`);
  }
  const code = fs.readFileSync(file, "utf8");
  if (/DEV_ACTIVATION_KEY|\/api\/auth\/dev\/activate/.test(code)) {
    errors.push(`Legacy dev activation reference found in ${path.relative(FRONTEND_DIR, file)}`);
  }
}

// 2. Validate CSS files (non-empty and balanced braces outside comments/strings)
for (const file of cssFiles) {
  const raw = fs.readFileSync(file, "utf8");
  if (!raw.trim()) {
    errors.push(`Empty CSS file: ${path.relative(FRONTEND_DIR, file)}`);
    continue;
  }
  const stripped = raw
    .replace(/\/\*[\s\S]*?\*\//g, "")
    .replace(/"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'/g, "");
  let depth = 0;
  for (const ch of stripped) {
    if (ch === "{") depth++;
    else if (ch === "}") depth--;
    if (depth < 0) break;
  }
  if (depth !== 0) {
    errors.push(`Unbalanced CSS braces (depth=${depth}) in ${path.relative(FRONTEND_DIR, file)}`);
  }
}

// 3. Validate HTML files (doctype, title, inline scripts, local script/css targets, no dev-activation panel)
for (const file of htmlFiles) {
  const html = fs.readFileSync(file, "utf8");
  const rel = path.relative(FRONTEND_DIR, file);
  if (!/<!DOCTYPE html>/i.test(html)) errors.push(`Missing <!DOCTYPE html> in ${rel}`);
  if (!/<title>[^<]+<\/title>/i.test(html)) errors.push(`Missing <title> in ${rel}`);
  if (/dev-activation-panel|DEV_ACTIVATION_KEY/i.test(html)) {
    errors.push(`Legacy dev-activation markup found in ${rel}`);
  }

  // Strip inline <script> and <style> bodies before checking static HTML src/href attributes
  const htmlWithoutInlineScripts = html.replace(/<script\b(?![^>]*\bsrc=)[^>]*>[\s\S]*?<\/script>/gi, "");

  const refRegex = /(?:src|href)=["']([^"']+)["']/gi;
  let match;
  while ((match = refRegex.exec(htmlWithoutInlineScripts)) !== null) {
    const ref = match[1].trim();
    if (
      !ref ||
      ref.includes("${") ||
      ref.startsWith("#") ||
      ref.startsWith("http://") ||
      ref.startsWith("https://") ||
      ref.startsWith("mailto:") ||
      ref.startsWith("tel:") ||
      ref.startsWith("javascript:") ||
      ref.startsWith("data:")
    ) {
      continue;
    }
    const cleanRef = ref.split("?")[0].split("#")[0];
    if (!cleanRef) continue;
    const resolved = path.resolve(path.dirname(file), cleanRef);
    if (!resolved.startsWith(FRONTEND_DIR) || !fs.existsSync(resolved)) {
      errors.push(`Broken local reference '${ref}' in ${rel}`);
    }
  }
}

if (errors.length > 0) {
  console.error("Frontend validation FAILED:");
  for (const e of errors) console.error(" - " + e);
  process.exit(1);
}

console.log(
  `Frontend validation PASSED: ${jsFiles.length} JS files, ${cssFiles.length} CSS files, ${htmlFiles.length} HTML files verified.`
);
