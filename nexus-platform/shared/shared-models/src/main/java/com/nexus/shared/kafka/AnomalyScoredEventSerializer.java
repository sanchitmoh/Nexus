package com.nexus.shared.kafka;

import com.nexus.proto.ingestion.v1.AnomalyScoredRecord;
import com.nexus.shared.model.AnomalyScoredEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;

public final class AnomalyScoredEventSerializer extends SchemaRegistryDelegatingSerializer<AnomalyScoredEvent, AnomalyScoredRecord> {

    private final TelemetryProtoMapper mapper = new TelemetryProtoMapper();

    @Override
    protected AnomalyScoredRecord toMessage(AnomalyScoredEvent data) {
        return mapper.toProto(data);
    }
}
