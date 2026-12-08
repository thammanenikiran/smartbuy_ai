import { sleep } from "k6";
import { TREND_STATS, loadPoolSessions } from "./lib/config.js";
import { executeMixedWorkload } from "./lib/scenarios.js";

export const options = {
  stages: [
    { duration: "15s", target: 25 },
    { duration: "20s", target: 50 },
    { duration: "20s", target: 100 },
    { duration: "20s", target: 150 },
    { duration: "20s", target: 200 },
    { duration: "15s", target: 0 },
  ],
  summaryTrendStats: TREND_STATS,
  thresholds: {
    // Safety abort circuit breaker to prevent crashing local Windows/WSL host under extreme saturation
    http_req_failed: [{ threshold: "rate<0.35", abortOnFail: true, delayAbortEval: "20s" }],
    http_req_duration: [{ threshold: "p(95)<12000", abortOnFail: true, delayAbortEval: "20s" }],
  },
};

export function setup() {
  return loadPoolSessions();
}

export default function (data) {
  executeMixedWorkload(data);
  sleep(0.1);
}
