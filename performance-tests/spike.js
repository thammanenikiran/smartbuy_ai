import { sleep } from "k6";
import { TREND_STATS, loadPoolSessions } from "./lib/config.js";
import { executeMixedWorkload } from "./lib/scenarios.js";

export const options = {
  stages: [
    { duration: "10s", target: 10 },
    { duration: "20s", target: 10 },
    { duration: "10s", target: 120 },
    { duration: "25s", target: 120 },
    { duration: "10s", target: 10 },
    { duration: "20s", target: 10 },
    { duration: "5s", target: 0 },
  ],
  summaryTrendStats: TREND_STATS,
  thresholds: {
    http_req_failed: [{ threshold: "rate<0.25", abortOnFail: true, delayAbortEval: "15s" }],
  },
};

export function setup() {
  return loadPoolSessions();
}

export default function (data) {
  executeMixedWorkload(data);
  sleep(0.15);
}
