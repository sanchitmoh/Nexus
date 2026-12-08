package com.nexus.stream.metrics;

import java.time.Instant;
import java.util.Map;

public record MetricAggregate(
        String tenantId,
        String serviceName,
        String environment,
        String metricName,
        String unit,
        String windowKind,
        Instant windowStart,
        Instant windowEnd,
        long sampleCount,
        double average,
        double p50,
        double p95,
        double p99,
        double max,
        double ratePerSecond,
        Map<String, String> labels
) {
    public MetricAggregate {
        labels = labels == null ? Map.of() : Map.copyOf(labels);
    }
}
