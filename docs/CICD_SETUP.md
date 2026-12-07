# SmartBuy AI — GitHub Actions CI/CD Setup Guide

## 1. Workflow Overview

| Workflow File | Triggers | Purpose | Permissions |
|---|---|---|---|
| [ci.yml](../../.github/workflows/ci.yml) | `push` (`main`), `pull_request` (`main`), `workflow_dispatch` | Frontend HTML/CSS/JS validation, Maven Java 21 compile + unit + integration tests, full-stack Playwright Chromium E2E against MySQL `8.0.46`, Surefire & Playwright artifact uploads | `contents: read` |
| [security.yml](../../.github/workflows/security.yml) | `push` (`main`), `pull_request` (`main`), weekly Monday `03:00 UTC`, `workflow_dispatch` | `.env`/secret hygiene check, Trivy secret & misconfiguration scan, Compose config validation, Maven/npm CVE scan, Trivy Docker image CVE scan | `contents: read` |
| [docker-build.yml](../../.github/workflows/docker-build.yml) | `push` (`main`), `pull_request` (`main`), `workflow_dispatch` | Builds backend & frontend images, runs isolated Compose `prod` smoke test (health, Flyway `V1`–`V3`, Nginx proxy, prod registration block), publishes private GHCR images on `main` only (never from PRs) | `contents: read` (`packages: write` on `publish-ghcr` only) |
| [deploy-manual.yml](../../.github/workflows/deploy-manual.yml) | `workflow_dispatch` only | Manual approval-gated deployment to `staging` or `production` using immutable GHCR `sha-...` tags and `docker-compose.prod.yml` | `contents: read`, `packages: read` |

---

## 2. Required GitHub Repository & Environment Setup

Before pushing and running automated GHCR / deployment workflows, configure the following in your GitHub repository (`Settings`):

### 2.1. Push Local Repository to GitHub
```bash
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

### 2.2. Branch Protection Rules (`Settings -> Branches -> Add rule` on `main`)
Enable:
- **Require a pull request before merging**
- **Require status checks to pass before merging**:
  - `Validate Frontend (HTML, CSS, JS)`
  - `Backend Compile, Unit & Integration Tests (Java 21)`
  - `Full-Stack E2E & Frontend Tests (Isolated MySQL 8)`
  - `Secret Scan, Git Exclusion & Compose Validation`
  - `Maven & npm Dependency CVE Scan`
  - `Docker Image Vulnerability Scan (Backend & Frontend)`
  - `Build Docker Images & Verify Isolated Compose Stack`

### 2.3. GitHub Container Registry (GHCR) Visibility
- `docker-build.yml` uses the built-in `GITHUB_TOKEN` (`packages: write` scoped strictly to `publish-ghcr` on non-PR `main` builds).
- Newly published packages (`ghcr.io/<owner>/smartbuy-backend` and `ghcr.io/<owner>/smartbuy-frontend`) default to **private** visibility on GitHub Packages. Verify under **GitHub Packages -> Package settings** that visibility remains **Private**.

### 2.4. GitHub Environments (`Settings -> Environments`)
Create two environments: `staging` and `production`.
- Under `production`, enable **Required reviewers** so `deploy-manual.yml` pauses for explicit human sign-off before execution.
- Configure **Environment Secrets** (never commit these to Git):
  - `DEPLOY_HOST`: Target server hostname or IP
  - `DEPLOY_PORT`: SSH port (default `22`)
  - `DEPLOY_USER`: Least-privilege SSH deploy user with Docker access
  - `DEPLOY_SSH_KEY`: Private SSH key for deployment
  - `DEPLOY_APP_DIR`: Server directory holding `docker-compose.prod.yml`
  - `DB_PASSWORD`: Least-privilege MySQL application password (`smartbuy_app`)
  - `MYSQL_ROOT_PASSWORD`: Distinct MySQL root password
  - `JWT_SECRET`: Base64-encoded >=256-bit HMAC signing key
  - `GHCR_READ_TOKEN`: Fine-grained PAT with `read:packages` scope (used on remote host to pull private GHCR images)
- Configure **Environment Variables**:
  - `DB_NAME`: `smartbuy_db`
  - `DB_USERNAME`: `smartbuy_app`
  - `FRONTEND_ALLOWED_ORIGINS`: Production HTTPS origin(s), e.g. `https://shop.yourdomain.com`

---

## 3. Verifying Workflows Locally Before Pushing
```powershell
# 1. Validate frontend HTML, CSS, and JS
node scripts/validate-frontend.js

# 2. Run split unit & integration suites
mvn -B clean test "-Dtest=!*IntegrationTest,!*WebMvcTest"
mvn -B test "-Dtest=*IntegrationTest,*WebMvcTest"

# 3. Validate all Compose configurations
docker compose config --quiet
docker compose -f docker-compose.yml -f docker-compose.dev.yml config --quiet
docker compose -f docker-compose.prod.yml config --quiet
```
