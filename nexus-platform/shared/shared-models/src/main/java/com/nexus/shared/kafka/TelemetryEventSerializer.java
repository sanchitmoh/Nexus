package com.nexus.shared.kafka;

import com.nexus.proto.ingestion.v1.TelemetryRecord;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.proto.TelemetryProtoMapper;

public final class TelemetryEventSerializer extends SchemaRegistryDelegatingSerializer<TelemetryEvent, TelemetryRecord> {

    private final TelemetryProtoMapper mapper = new TelemetryProtoMapper();

    @Override
    protected TelemetryRecord toMessage(TelemetryEvent data) {
        return mapper.toProto(data);
    }
}
