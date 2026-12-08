package com.nexus.stream.anomaly;

import com.nexus.shared.model.TelemetryEvent;
import java.io.Serializable;

public record SpanAnomalyKey(
        String tenantId,
        String serviceName,
        String environment,
        String operationName
) implements Serializable {

    public static SpanAnomalyKey from(TelemetryEvent.SpanTelemetryEvent event) {
        return new SpanAnomalyKey(
                event.tenantId(),
                event.serviceName(),
                event.environment(),
                event.operationName()
        );
    }
}
