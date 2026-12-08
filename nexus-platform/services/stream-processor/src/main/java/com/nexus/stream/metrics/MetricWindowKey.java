package com.nexus.stream.metrics;

import com.nexus.shared.model.TelemetryEvent;
import java.io.Serializable;
import java.util.Map;
import java.util.TreeMap;

public record MetricWindowKey(
        String tenantId,
        String serviceName,
        String environment,
        String metricName,
        String unit,
        Map<String, String> labels
) implements Serializable {

    public MetricWindowKey {
        labels = labels == null ? Map.of() : Map.copyOf(new TreeMap<>(labels));
    }

    public static MetricWindowKey from(TelemetryEvent.MetricTelemetryEvent event) {
        return new MetricWindowKey(
                event.tenantId(),
                event.serviceName(),
                event.environment(),
                event.metricName(),
                event.unit(),
                event.labels()
        );
    }
}
