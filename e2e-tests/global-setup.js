const fs = require("fs");
const os = require("os");
const path = require("path");
const http = require("http");
const net = require("net");
const { spawn } = require("child_process");

const BACKEND_DIR = path.resolve(__dirname, "..");
const FRONTEND_DIR = fs.existsSync(path.join(BACKEND_DIR, "frontend"))
  ? path.join(BACKEND_DIR, "frontend")
  : "C:\\Users\\kk139\\Smartbuy_frontend";
const JAR_PATH = path.join(BACKEND_DIR, "target", "smartbuy-backend-0.0.1-SNAPSHOT.jar");
const H2_JAR = process.env.H2_JAR
  || path.join(os.homedir(), ".m2", "repository", "com", "h2database", "h2", "2.3.232", "h2-2.3.232.jar");
const TEST_PROPS = path.join(BACKEND_DIR, "src", "test", "resources", "application-test.properties");
const RUNTIME_FILE = path.join(__dirname, ".runtime.json");
const BACKEND_LOG = path.join(__dirname, "backend-e2e.log");

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".woff2": "font/woff2"
};

function getFreePort(startPort) {
  return new Promise((resolve) => {
    const srv = net.createServer();
    srv.unref();
    srv.on("error", () => resolve(getFreePort(startPort + 1)));
    srv.listen(startPort, "127.0.0.1", () => {
      const port = srv.address().port;
      srv.close(() => resolve(port));
    });
  });
}

function startFrontendServer(port) {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      const cleanUrl = (req.url || "/").split("?")[0];
      let relPath = decodeURIComponent(cleanUrl);
      if (relPath === "/") relPath = "/index.html";
      if (relPath.endsWith("/")) relPath += "index.html";

      const targetPath = path.normalize(path.join(FRONTEND_DIR, relPath));
      if (!targetPath.startsWith(FRONTEND_DIR)) {
        res.writeHead(403);
        res.end("Forbidden");
        return;
      }

      fs.readFile(targetPath, (err, content) => {
        if (err) {
          res.writeHead(404);
          res.end("Not found");
          return;
        }
        const ext = path.extname(targetPath).toLowerCase();
        res.writeHead(200, { "Content-Type": MIME_TYPES[ext] || "application/octet-stream" });
        res.end(content);
      });
    });

    server.listen(port, "127.0.0.1", () => resolve(server));
  });
}

async function waitForHealth(url, timeoutMs = 75000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const resp = await fetch(`${url}/api/v1/health`);
      if (resp.ok) {
        const json = await resp.json();
        if (json && json.status === "RUNNING") {
          // Ensure JPA / CommandLineRunner bootstrap has completed
          await new Promise((r) => setTimeout(r, 1000));
          return true;
        }
      }
    } catch {
      // poll until healthy
    }
    await new Promise((r) => setTimeout(r, 800));
  }
  throw new Error(`Timed out waiting for isolated backend health at ${url}`);
}

module.exports = async () => {
  const backendPort = await getFreePort(8089);
  const frontendPort = await getFreePort(5511);
  const apiBase = `http://localhost:${backendPort}`;
  const frontendBase = `http://127.0.0.1:${frontendPort}`;

  const useMysql = process.env.E2E_USE_MYSQL === "true" && Boolean(process.env.DB_PASSWORD);
  const allowedOrigins = `${frontendBase},http://localhost:${frontendPort},http://127.0.0.1:5500,http://localhost:5500`;
  const out = fs.openSync(BACKEND_LOG, "w");

  let args;
  const env = { ...process.env };
  let dbMode = "H2_ISOLATED_MYSQL_MODE";

  if (useMysql) {
    dbMode = `MYSQL_${process.env.DB_NAME || "smartbuy_test_db"}`;
    if (env.DB_NAME === "smartbuy_db") {
      throw new Error("Refusing to run E2E suite against business database 'smartbuy_db'.");
    }
    env.SPRING_PROFILES_ACTIVE = "dev";
    env.DB_NAME = env.DB_NAME || "smartbuy_test_db";
    env.AUTH_AUTO_ACTIVATE_ON_REGISTER = "true";
    env.OTP_ENABLED = "false";
    env.ADMIN_BOOTSTRAP_EMAIL = env.ADMIN_BOOTSTRAP_EMAIL || "bootstrap-admin@smartbuy.ai";
    env.ADMIN_BOOTSTRAP_PASSWORD = env.ADMIN_BOOTSTRAP_PASSWORD || "BootstrapAdmin123!";
    env.ADMIN_BOOTSTRAP_FULL_NAME = env.ADMIN_BOOTSTRAP_FULL_NAME || "Bootstrap Test Admin";
    env.ADMIN_BOOTSTRAP_PHONE = env.ADMIN_BOOTSTRAP_PHONE || "9999999999";
    args = [
      "-jar", JAR_PATH,
      `--server.port=${backendPort}`,
      `--app.cors.allowed-origins=${allowedOrigins}`
    ];
  } else {
    args = [
      "-cp", JAR_PATH,
      `-Dloader.path=${H2_JAR}`,
      "org.springframework.boot.loader.launch.PropertiesLauncher",
      `--server.port=${backendPort}`,
      "--spring.profiles.active=dev,test",
      `--spring.config.additional-location=file:${TEST_PROPS.replace(/\\/g, "/")}`,
      `--app.cors.allowed-origins=${allowedOrigins}`
    ];
  }

  const backendProc = spawn("java", args, {
    cwd: BACKEND_DIR,
    env,
    detached: false,
    stdio: ["ignore", out, out]
  });

  await waitForHealth(apiBase, 75000);
  const frontendServer = await startFrontendServer(frontendPort);

  global.__SMARTBUY_FRONTEND_SERVER__ = frontendServer;
  fs.writeFileSync(
    RUNTIME_FILE,
    JSON.stringify(
      {
        apiBase,
        frontendBase,
        backendPort,
        frontendPort,
        backendPid: backendProc.pid,
        dbMode,
        adminEmail: env.ADMIN_BOOTSTRAP_EMAIL || "bootstrap-admin@smartbuy.ai",
        adminPassword: env.ADMIN_BOOTSTRAP_PASSWORD || "BootstrapAdmin123!"
      },
      null,
      2
    )
  );
};
