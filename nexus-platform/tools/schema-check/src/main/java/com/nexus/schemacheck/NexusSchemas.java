package com.nexus.schemacheck;

import com.nexus.proto.dlq.v1.DlqEnvelopeRecord;
import com.nexus.proto.ingestion.v1.AnomalyScoredRecord;
import com.nexus.proto.ingestion.v1.TelemetryRecord;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchema;
import java.util.List;

/**
 * The canonical map of Kafka value subjects (TopicNameStrategy: {@code <topic>-value}) to the
 * local protobuf schema each one carries. Derived from the compiled descriptors in
 * {@code shared-proto}, so it can never drift from the code the platform actually produces.
 */
public final class NexusSchemas {

    private NexusSchemas() {
    }

    public static List<SubjectSchema> defaultSubjects() {
        ProtobufSchema telemetry = new ProtobufSchema(TelemetryRecord.getDescriptor());
        ProtobufSchema anomaly = new ProtobufSchema(AnomalyScoredRecord.getDescriptor());
        ProtobufSchema dlq = new ProtobufSchema(DlqEnvelopeRecord.getDescriptor());
        return List.of(
                new SubjectSchema("raw.traces-value", telemetry),
                new SubjectSchema("raw.metrics-value", telemetry),
                new SubjectSchema("raw.logs-value", telemetry),
                new SubjectSchema("anomaly.scored-value", anomaly),
                new SubjectSchema("raw.traces.dlq-value", dlq),
                new SubjectSchema("raw.metrics.dlq-value", dlq),
                new SubjectSchema("raw.logs.dlq-value", dlq));
    }
}
