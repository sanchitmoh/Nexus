import grpc from 'k6/net/grpc';
import { check } from 'k6';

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

export default function () {
  const client = new grpc.Client();
  loadProto(client);
  client.connect(__ENV.INGESTION_GATEWAY_ADDR || 'localhost:4317', {
    plaintext: true,
  });

  const response = client.invoke('nexus.ingestion.v1.TelemetryService/ExportTraces', {
    spans: [
      {
        tenant: {
          tenant_id: '',
          service_name: 'k6-invalid',
          environment: 'ci',
        },
        metadata: {
          event_id: 'invalid-span',
          route_key: 'invalid-route',
          observed_at_unix_nano: Date.now() * 1_000_000,
          schema_version: '1',
          source: 'k6',
        },
        trace: {
          trace_id: '',
          span_id: '',
          parent_span_id: '',
        },
        operation_name: '',
        start_time_unix_nano: Date.now() * 1_000_000,
        duration_nanos: 1_000_000,
        kind: 'SPAN_KIND_SERVER',
        status_code: 'SPAN_STATUS_CODE_ERROR',
        status_message: 'synthetic invalid payload',
      },
    ],
  });

  check(response, {
    'gRPC response succeeded': (value) => !value.error,
    'payload rejected': (value) => value && value.message && value.message.result.rejected >= 1,
    'payload routed to DLQ': (value) => value && value.message && value.message.result.dlq_routed >= 1,
  });

  client.close();
}
