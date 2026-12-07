const fs = require("fs");
const path = require("path");
const { execSync } = require("child_process");

const RUNTIME_FILE = path.join(__dirname, ".runtime.json");

module.exports = async () => {
  if (global.__SMARTBUY_FRONTEND_SERVER__) {
    if (typeof global.__SMARTBUY_FRONTEND_SERVER__.closeAllConnections === "function") {
      global.__SMARTBUY_FRONTEND_SERVER__.closeAllConnections();
    }
    global.__SMARTBUY_FRONTEND_SERVER__.close();
  }

  if (fs.existsSync(RUNTIME_FILE)) {
    try {
      const runtime = JSON.parse(fs.readFileSync(RUNTIME_FILE, "utf8"));
      if (runtime.backendPid) {
        try {
          execSync(`taskkill /pid ${runtime.backendPid} /T /F`, { stdio: "ignore" });
        } catch {
          // already terminated
        }
      }
    } finally {
      fs.unlinkSync(RUNTIME_FILE);
    }
  }
};
