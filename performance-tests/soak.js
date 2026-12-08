import { sleep } from "k6";
import { TREND_STATS, loadPoolSessions } from "./lib/config.js";
import { executeMixedWorkload } from "./lib/scenarios.js";

export const options = {
  vus: parseInt(__ENV.SOAK_VUS || "30", 10),
  duration: __ENV.SOAK_DURATION || "120s",
  summaryTrendStats: TREND_STATS,
  thresholds: {
    http_req_failed: [{ threshold: "rate<0.05", abortOnFail: true, delayAbortEval: "30s" }],
    http_req_duration: ["p(95)<3000"],
  },
};

export function setup() {
  return loadPoolSessions();
}

export default function (data) {
  executeMixedWorkload(data);
  sleep(0.25);
}
