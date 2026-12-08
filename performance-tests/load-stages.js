import { sleep } from "k6";
import { TREND_STATS, loadPoolSessions } from "./lib/config.js";
import { executeMixedWorkload } from "./lib/scenarios.js";

const STAGE_PROFILE = __ENV.STAGE_PROFILE || "gradual";

function buildStages() {
  switch (STAGE_PROFILE) {
    case "vu10":
      return [
        { duration: "10s", target: 10 },
        { duration: "30s", target: 10 },
        { duration: "5s", target: 0 },
      ];
    case "vu25":
      return [
        { duration: "10s", target: 25 },
        { duration: "30s", target: 25 },
        { duration: "5s", target: 0 },
      ];
    case "vu50":
      return [
        { duration: "10s", target: 50 },
        { duration: "30s", target: 50 },
        { duration: "5s", target: 0 },
      ];
    case "vu100":
      return [
        { duration: "15s", target: 100 },
        { duration: "30s", target: 100 },
        { duration: "10s", target: 0 },
      ];
    case "gradual":
    default:
      return [
        { duration: "15s", target: 10 },
        { duration: "20s", target: 10 },
        { duration: "15s", target: 25 },
        { duration: "20s", target: 25 },
        { duration: "15s", target: 50 },
        { duration: "20s", target: 50 },
        { duration: "15s", target: 100 },
        { duration: "20s", target: 100 },
        { duration: "10s", target: 0 },
      ];
  }
}

export const options = {
  stages: buildStages(),
  summaryTrendStats: TREND_STATS,
  thresholds: {
    http_req_failed: [{ threshold: "rate<0.15", abortOnFail: true, delayAbortEval: "15s" }],
  },
};

export function setup() {
  return loadPoolSessions();
}

export default function (data) {
  executeMixedWorkload(data);
  sleep(0.2);
}
