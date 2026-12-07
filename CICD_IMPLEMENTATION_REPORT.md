# SmartBuy AI — CI/CD Pipeline Implementation Report

## 1. Executive Summary
Implemented a full GitHub Actions CI/CD, container automation, security scanning, and manual production delivery pipeline for SmartBuy AI without altering application business logic, exposing sensitive credentials, or disturbing the local MySQL persistent volume (`mysql_data`).

All locally executable CI/CD checks — frontend HTML/CSS/JS validation, split Maven unit & integration tests, Playwright Chromium E2E regression tests, Docker Compose config validation, hardened non-root container builds, workflow YAML validation, and Trivy security scans — passed after final edits.

---

## 2. Implemented CI/CD Workflows & Infrastructure Files

| Artifact | Purpose & Triggers |
|---|---|
| [.github/workflows/ci.yml](.github/workflows/ci.yml) | Runs on `push` (`main`), `pull_request` (`main`), and `workflow_dispatch`. Stages: `frontend-validate` (`scripts/validate-frontend.js`), `backend-ci` (Java 21 + Maven cache, `compile`, split unit & integration suites, JAR package, `target/surefire-reports/` artifact), and `e2e-playwright-mysql` (MySQL `8.0.46` service + Chromium Playwright E2E + HTML/trace artifact upload). |
| [.github/workflows/security.yml](.github/workflows/security.yml) | Runs on `push` (`main`), `pull_request` (`main`), weekly schedule (`0 3 * * 1`), and `workflow_dispatch`. Stages: `secret-and-git-hygiene` (full-history checkout, `.env`/key exclusion, Compose config checks, Trivy secret/misconfig scan), `dependency-vulnerability-scan` (Maven + `npm audit --omit=dev` + Trivy), and `container-image-scan` (Trivy image scan on backend & frontend). |
| [.github/workflows/docker-build.yml](.github/workflows/docker-build.yml) | Runs on `push` (`main`), `pull_request` (`main`), and `workflow_dispatch`. Job `build-and-verify-stack` starts isolated Compose (`prod` profile), verifies healthchecks, Flyway `V1`–`V3`, Nginx proxy routes, disabled Swagger/dev bypass, and tears down cleanly. Job `publish-ghcr` publishes private GHCR images tagged by `sha-<short>` / `1.0.0-sha-<sha>` / `latest` **only** on non-PR `main` builds. |
| [.github/workflows/deploy-manual.yml](.github/workflows/deploy-manual.yml) | Manual `workflow_dispatch` template gated by GitHub Environment (`staging` / `production`), immutable `image_tag` check, SSH pull, `docker-compose.prod.yml` rollout preserving `mysql_data`, and post-deploy healthchecks. |
| [docker-compose.prod.yml](docker-compose.prod.yml) | Production Compose pulling versioned GHCR images with `SPRING_PROFILES_ACTIVE=prod`, `AUTH_AUTO_ACTIVATE_ON_REGISTER=false`, `OTP_ENABLED=false`, internal-only `mysql` (`3306`) & `backend` (`8080`), public `80:8080` non-root Nginx, log rotation, and named `mysql_data` persistence. |
| [scripts/validate-frontend.js](scripts/validate-frontend.js) | Zero-dependency validator checking V8 JS syntax (`node --check`), CSS brace balance, HTML doctype/title/link integrity, and zero legacy `DEV_ACTIVATION_KEY` leftovers. |
| [.trivyignore](.trivyignore) | Tracks explicit justifications and `exp:2027-06-01` expiry for non-applicable Spring 7-only CVEs (`CVE-2026-47884` XsltViewResolver, `CVE-2026-47890` SSE view rendering) on Spring Boot 3.5.16. |
| Documentation | [docs/CICD_SETUP.md](docs/CICD_SETUP.md), [docs/DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md), [docs/ROLLBACK_GUIDE.md](docs/ROLLBACK_GUIDE.md) |

---

## 3. Security & Container Hardening Improvements Applied
- **Non-Root Frontend Nginx Image (`frontend/Dockerfile`, `frontend/nginx.conf`, `docker-compose*.yml`):** Switched from root `nginx:1.27-alpine` (Alpine `3.21.3` EOL with 80 OS CVEs + `AVD-DS-0002`) to rootless `nginxinc/nginx-unprivileged:alpine` (`USER 101`, `listen 8080`, `apk upgrade --no-cache`, host port `${FRONTEND_PORT:-80}:8080`).
- **Backend Base OS Patching (`Dockerfile`):** Added `apk update && apk upgrade --no-cache` to runtime `eclipse-temurin:21-jre-alpine` (`alpine 3.24.4`).
- **Java Dependency Patch Upgrades (`pom.xml`):** Pinned `<tomcat.version>10.1.59</tomcat.version>` and `<jackson-bom.version>2.21.7</jackson-bom.version>`, resolving 11 fixable `HIGH`/`CRITICAL` Jackson & Tomcat CVEs detected by Trivy.
- **Least-Privilege GitHub Permissions:** Every workflow restricts default `permissions: contents: read`; `packages: write` applies solely to `publish-ghcr` on `main`.
- **Responsive Audit Stabilization (`frontend/recommendations.html`):** Replaced inline `font-size: 2.8rem` on `.ai-hero-header .hero-title` with `clamp(1.9rem, 5vw, 2.8rem)`, eliminating an 18 px mobile (`375 px`) horizontal overflow during Chromium E2E responsiveness checks while preserving desktop styling.

---

## 4. Local Validation Results (Executed After Final Edits)

| Verification Check | Scope & Outcome |
|---|---|
| `node scripts/validate-frontend.js` | **PASSED** (`31` JS files, `10` CSS files, `37` HTML files verified; `0` errors) |
| Split Backend Unit Tests (`mvn -B clean test "-Dtest=!*IntegrationTest,!*WebMvcTest"`) | **44 tests run, 0 failures, 0 errors, 0 skipped** (`7.043 s`) |
| Split Backend Integration Tests (`mvn -B test "-Dtest=*IntegrationTest,*WebMvcTest"`) | **27 tests run, 0 failures, 0 errors, 0 skipped** (`23.430 s`) |
| Full Maven Build & Verify (`mvn -B clean verify` post `pom.xml` update) | **71 tests run, 0 failures, 0 errors, 0 skipped** (`30.091 s`) |
| Playwright Chromium E2E (`npx playwright test --reporter=list`) | **7 passed (1.7m)** across all 5 spec suites (`01`–`05`) |
| Compose Config Validation (`dev`, `dev` override, `prod`) | `exit=0` for all 3 configurations |
| Live Compose Stack (`docker compose up -d --build`) | `smartbuy-mysql`, `smartbuy-backend`, `smartbuy-frontend` all **Up (healthy)**; `/api/v1/health` -> `RUNNING`; `/actuator/health` -> `UP` |
| Trivy Filesystem & Secret/Misconfig Scan | **exit=0** (`0` unignored `CRITICAL`/`HIGH`, `0` secrets, `0` misconfigurations) |
| Trivy Backend Image Scan (`smartbuy_backend-backend:latest`) | **Total: 0 (HIGH: 0, CRITICAL: 0)** (`exit=0`, `alpine 3.24.4`) |
| Trivy Frontend Image Scan (`smartbuy_backend-frontend:latest`) | **Total: 0 (HIGH: 0, CRITICAL: 0)** (`exit=0`, `alpine 3.24.2`) |
| GitHub Workflow YAML Validation (`mikefarah/yq:4`) | **YAML exit=0** across all 4 workflows |
| `e2e-tests` `npm audit --omit=dev` | **0 vulnerabilities** |

---

## 5. Actions Requiring User's GitHub Account / Permissions
These steps cannot run locally without your GitHub remote repository URL and account settings:
1. **Remote & Initial Push:** Provide your GitHub repository URL (`git remote add origin <URL> && git push -u origin main`).
2. **Branch Protection (`main`):** Configure required status checks per [docs/CICD_SETUP.md](docs/CICD_SETUP.md).
3. **GHCR Package Visibility:** Confirm `smartbuy-backend` and `smartbuy-frontend` remain **Private** under GitHub Packages after first `main` build.
4. **GitHub Environments (`staging` / `production`):** Add required reviewers and environment secrets (`DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, `DEPLOY_APP_DIR`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `JWT_SECRET`, `GHCR_READ_TOKEN`, `FRONTEND_ALLOWED_ORIGINS`) when ready to enable manual deployments.
