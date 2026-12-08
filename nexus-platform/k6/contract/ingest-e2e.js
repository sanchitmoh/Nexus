import grpc from 'k6/net/grpc';
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    checks: ['rate==1.0'],
    grpc_req_duration: ['p(95)<500'],
  },
};

function loadProto(client) {
  const roots = [
    '../../shared/shared-proto/src/main/proto',
    '../shared/shared-proto/src/main/proto',
    'shared/shared-proto/src/main/proto',
  ];

  for (const root of roots) {
    try {
      client.load([root], 'nexus/ingestion/v1/telemetry.proto');
      return;
    } catch (error) {
      // Try the next root.
    }
  }

  throw new Error('Unable to load nexus/ingestion/v1/telemetry.proto');
}

function buildSpan(index, traceId) {
  return {
    tenant: {
      tenant_id: 'tenant-k6',
      service_name: 'k6-ingest',
      environment: 'ci',
    },
    metadata: {
      event_id: `span-${index}`,
      route_key: traceId,
      observed_at_unix_nano: Date.now() * 1_000_000,
      schema_version: '1',
      source: 'k6',
      tags: {
        suite: 'ingest-e2e',
      },
    },
    trace: {
      trace_id: traceId,
      span_id: `span-${index}`,
      parent_span_id: '',
    },
    operation_name: 'k6.synthetic.request',
    start_time_unix_nano: Date.now() * 1_000_000,
    duration_nanos: 1_000_000,
    kind: 'SPAN_KIND_SERVER',
    status_code: 'SPAN_STATUS_CODE_OK',
    status_message: '',
    attributes: {
      http_method: 'GET',
    },
    resource_attributes: {
      service_namespace: 'k6',
    },
  };
}

function pollClickHouse(traceId) {
  const clickHouseUrl = __ENV.CLICKHOUSE_HTTP_URL;
  if (!clickHouseUrl) {
    return true;
  }

  const sql = `SELECT count() FROM nexus.traces WHERE trace_id = '${traceId}' FORMAT TabSeparatedRaw`;

  for (let attempt = 0; attempt < 10; attempt += 1) {
    const response = http.post(clickHouseUrl, sql, {
      headers: {
        'Content-Type': 'text/plain',
      },
    });
    const count = Number((response.body || '').trim());
    if (count >= 1000) {
      return true;
    }
    sleep(0.5);
  }

  return false;
}

export default function () {
  const client = new grpc.Client();
  loadProto(client);
  client.connect(__ENV.INGESTION_GATEWAY_ADDR || 'localhost:4317', {
    plaintext: true,
  });

  const traceId = `trace-${Date.now()}`;
  const spans = Array.from({ length: 1000 }, (_, index) => buildSpan(index, traceId));

  const response = client.invoke('nexus.ingestion.v1.TelemetryService/ExportTraces', {
    spans,
  });

  check(response, {
    'gRPC response succeeded': (value) => !value.error,
    'all spans accepted': (value) => value && value.message && value.message.result.accepted === 1000,
    'no duplicates reported': (value) => value && value.message && value.message.result.duplicates === 0,
  });

  check(pollClickHouse(traceId), {
    'ClickHouse verification passed or was skipped': (value) => value === true,
  });

  client.close();
}
