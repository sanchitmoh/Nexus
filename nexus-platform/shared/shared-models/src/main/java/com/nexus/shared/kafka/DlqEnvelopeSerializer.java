package com.nexus.shared.kafka;

import com.nexus.proto.dlq.v1.DlqEnvelopeRecord;
import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.proto.DlqProtoMapper;

public final class DlqEnvelopeSerializer extends SchemaRegistryDelegatingSerializer<DlqEnvelope, DlqEnvelopeRecord> {

    private final DlqProtoMapper mapper = new DlqProtoMapper();

    @Override
    protected DlqEnvelopeRecord toMessage(DlqEnvelope data) {
        return mapper.toProto(data);
    }
}
