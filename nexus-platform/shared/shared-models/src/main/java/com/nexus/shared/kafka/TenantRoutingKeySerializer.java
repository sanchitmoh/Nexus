package com.nexus.shared.kafka;

import com.nexus.shared.model.TenantRoutingKey;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.kafka.common.serialization.Serializer;

public final class TenantRoutingKeySerializer implements Serializer<TenantRoutingKey> {

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        // No-op.
    }

    @Override
    public byte[] serialize(String topic, TenantRoutingKey data) {
        if (data == null) {
            return null;
        }
        return data.asStableString().getBytes(StandardCharsets.UTF_8);
    }
}
