# SmartBuy AI — Deployment & Operations Guide

## 1. Prerequisites & Environment Profiles

### 1.1. System Requirements
- **Java**: OpenJDK 21 or higher
- **Build Tool**: Apache Maven 3.9+
- **Database**: MySQL 8.0+
- **Containerization (Optional)**: Docker 24+ & Docker Compose v2+

### 1.2. Profiles Configuration
The backend supports three distinct profiles:

| Profile | Purpose | Database | Flyway | Logging |
| :--- | :--- | :--- | :--- | :--- |
| `dev` | Local development & testing | Local MySQL 8.0 | `migrate` enabled | `DEBUG` for `com.smartbuy` |
| `test` | Automated test suite execution | In-memory H2 / test MySQL | `migrate` enabled | `INFO` |
| `prod` | High-availability production | Managed MySQL / Aurora | `validate` only | `WARN` / JSON structured |

---

## 2. Local Bare-Metal Execution

### 2.1. Environment Variables Configuration
Set the following environment variables or provide them via a local `.env` file:

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/smartbuy_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:SPRING_DATASOURCE_USERNAME = "root"
$env:SPRING_DATASOURCE_PASSWORD = "YourSecurePassword"
$env:JWT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"
$env:JWT_EXPIRATION_MS = "900000"
$env:JWT_REFRESH_EXPIRATION_MS = "604800000"
```

### 2.2. Build and Launch Application
```powershell
# Build executable jar
& "C:\Users\kk139\Downloads\apache-maven-3.9.16-bin\apache-maven-3.9.16\bin\mvn.cmd" clean package -DskipTests=false

# Run application
java -jar target/smartbuy-backend-0.0.1-SNAPSHOT.jar
```

The application starts on `http://localhost:8080`.

---

## 3. Docker & Containerized Deployment

A multi-stage `Dockerfile` and `docker-compose.yml` are provided in the repository root.

### 3.1. Build & Run with Docker Compose
```bash
docker compose up -d --build
```

This starts:
1. `smartbuy-mysql`: MySQL 8.0 container configured with healthchecks, persistent data volume, and initial schema.
2. `smartbuy-backend`: Spring Boot 3.5 application running OpenJDK 21 slim runtime.

### 3.2. Monitoring & Health
Check service health via Spring Boot Actuator:
```bash
curl http://localhost:8080/actuator/health
```

Expected response:
```json
{"status":"UP"}
```
