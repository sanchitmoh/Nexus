import http from "k6/http";
import { check, sleep } from "k6";

export const options = {
  thresholds: {
    checks: ["rate==1.0"],
    http_req_failed: ["rate<0.01"],
  },
};

const gatewayUrl = __ENV.INGEST_URL || "http://localhost:8080";
const queryUrl = __ENV.ALERT_QUERY_URL || "http://localhost:8082";
const tenantId = __ENV.NEXUS_TENANT_ID || "tenant-contract";

export default function () {
  const traceId = `trace-${Date.now()}`;
  const payload = JSON.stringify({
    spans: [
      {
        tenant: {
          tenantId,
          serviceName: "checkout",
          environment: "contract",
        },
        metadata: {
          eventId: `event-${traceId}`,
          routeKey: traceId,
          observedAtUnixNano: `${Date.now() * 1000000}`,
          schemaVersion: "1",
          source: "k6-alert-pipeline",
        },
        trace: {
          traceId,
          spanId: `span-${Date.now()}`,
        },
        operationName: "POST /checkout",
        startTimeUnixNano: `${Date.now() * 1000000}`,
        durationNanos: "15000000000",
        kind: "SPAN_KIND_SERVER",
        statusCode: "SPAN_STATUS_CODE_ERROR",
        statusMessage: "contract test synthetic error",
      },
    ],
  });

  const ingestResponse = http.post(`${gatewayUrl}/v1/traces`, payload, {
    headers: { "Content-Type": "application/json" },
  });

  check(ingestResponse, {
    "span ingest accepted": (response) => response.status >= 200 && response.status < 300,
  });

  sleep(5);

  const alertResponse = http.get(`${queryUrl}/v1/alerts/open`);
  check(alertResponse, {
    "alert query reachable": (response) => response.status === 200,
  });

  const incidentResponse = http.get(`${queryUrl}/v1/incidents`);
  check(incidentResponse, {
    "incident query reachable": (response) => response.status === 200,
  });
}
