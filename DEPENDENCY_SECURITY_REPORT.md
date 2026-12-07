# SmartBuy AI Dependency Security & Runtime Standardization Report

## 1. Executive Summary
Audited backend Maven dependencies (`mvn dependency:tree`), frontend E2E Node dependencies (`npm audit`), and Java build/runtime targeting. Upgraded Spring Boot parent and SpringDoc OpenAPI, resolved a known Apache Commons Lang recursion CVE (`CVE-2025-48924`), eliminated JDK 25 Mockito agent self-attach warnings, and standardized Java 21 bytecode compilation across `pom.xml` and `Dockerfile`.

---

## 2. Java 21 Standardization
- **Host Environment:** Local workstation has Java 25 (`jdk-25`, Java `25.0.1`) and JRE 8 installed (no local JDK 21 installation directory).
- **Build & Container Target (`pom.xml`, `Dockerfile`):**
  - Configured `<java.version>21</java.version>` and `<maven.compiler.release>21</maven.compiler.release>` in `pom.xml` (`maven-compiler-plugin` compiled 210 main sources + 20 test sources with `[debug parameters release 21]`).
  - Verified `Dockerfile` builds and runs on `eclipse-temurin:21-jdk-alpine` / `eclipse-temurin:21-jre-alpine` with `G1GC` (`-XX:+UseG1GC -XX:MaxRAMPercentage=75.0`) and non-root `smartbuy` user.
- **Surefire / Mockito Cleanliness (`pom.xml`):**
  - Added `maven-dependency-plugin` (`properties` goal) + `maven-surefire-plugin` (`-javaagent:${net.bytebuddy:byte-buddy-agent:jar} -XX:+EnableDynamicAgentLoading`), removing Mockito self-attach warnings under JDK 25.

---

## 3. Dependency Upgrades & Resolved Versions (`target/dependency-tree.txt`)

| Artifact | Before | After | Security / Stability Outcome |
|---|---:|---:|---|
| `org.springframework.boot:spring-boot-starter-parent` | `3.5.8` | `3.5.16` | Latest 3.5.x security & patch baseline |
| `org.springframework.security:spring-security-core` | `6.5.7` | `6.5.11` | Spring Security security/patch updates |
| `org.apache.tomcat.embed:tomcat-embed-core` | `10.1.49` | `10.1.55` | Embedded servlet HTTP/request-parsing fixes |
| `org.springframework:spring-webmvc` | *(3.5.8 BOM)* | `6.2.19` | Spring Framework 6.2.19 |
| `org.hibernate.orm:hibernate-core` | *(3.5.8 BOM)* | `6.6.53.Final` | Latest Hibernate 6.6 patch |
| `com.zaxxer:HikariCP` | *(3.5.8 BOM)* | `6.3.3` | Connection pool patch level |
| `com.fasterxml.jackson.core:jackson-databind` | *(3.5.8 BOM)* | `2.21.4` | JSON binding updates |
| `com.mysql:mysql-connector-j` | `9.5.0` | `9.7.0` | MySQL 8.0/9.x JDBC driver update |
| `org.flywaydb:flyway-core` | `11.7.2` | `11.7.2` | Schema migration engine |
| `org.springdoc:springdoc-openapi-starter-webmvc-ui` | `2.8.5` | `2.8.16` | Swagger / OpenAPI starter update |
| `org.webjars:swagger-ui` | `5.18.3` | `5.32.0` | UI XSS / WebJar patch update |
| `org.apache.commons:commons-lang3` | `3.17.0` | `3.18.0` | **Mitigates `CVE-2025-48924`** (uncontrolled recursion in `ClassUtils.getClass` `< 3.18.0`) |
| `io.jsonwebtoken:jjwt-*` | `0.12.6` | `0.12.6` | Current JJWT 0.12 line |

> [!NOTE]
> Even after upgrading `springdoc-openapi-starter-webmvc-ui` to `2.8.16`, `mvn dependency:tree` showed `commons-lang3` still resolving transitively at `3.17.0`. Pinned `<commons-lang3.version>3.18.0</commons-lang3.version>` explicitly in `pom.xml` and verified `org.apache.commons:commons-lang3:jar:3.18.0:compile` in `target/dependency-tree.txt`.

---

## 4. Node / Playwright E2E Audit (`e2e-tests`)
- Command: `npm audit --omit=dev` in `e2e-tests`.
- Result: `found 0 vulnerabilities`.
