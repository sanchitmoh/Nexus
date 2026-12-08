package com.nexus.stream.metrics;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public final class MetricStatisticsCalculator {

    private MetricStatisticsCalculator() {
    }

    public static MetricAggregate calculate(
            MetricWindowKey key,
            MetricAccumulator accumulator,
            String windowKind,
            Instant windowStart,
            Instant windowEnd
    ) {
        Duration duration = Duration.between(windowStart, windowEnd);
        double seconds = Math.max(1.0d, duration.toMillis() / 1000.0d);
        long sampleCount = accumulator.count();
        double average = sampleCount == 0 ? 0.0d : accumulator.sum() / sampleCount;
        List<Double> sortedValues = accumulator.values().stream()
                .sorted(Comparator.naturalOrder())
                .toList();

        return new MetricAggregate(
                key.tenantId(),
                key.serviceName(),
                key.environment(),
                key.metricName(),
                key.unit(),
                windowKind,
                windowStart,
                windowEnd,
                sampleCount,
                average,
                percentile(sortedValues, 0.50d),
                percentile(sortedValues, 0.95d),
                percentile(sortedValues, 0.99d),
                accumulator.max(),
                accumulator.sum() / seconds,
                key.labels()
        );
    }

    public static double percentile(List<Double> sortedValues, double percentile) {
        if (sortedValues.isEmpty()) {
            return 0.0d;
        }
        if (sortedValues.size() == 1) {
            return sortedValues.getFirst();
        }

        double index = percentile * (sortedValues.size() - 1);
        int lowerIndex = (int) Math.floor(index);
        int upperIndex = (int) Math.ceil(index);
        if (lowerIndex == upperIndex) {
            return sortedValues.get(lowerIndex);
        }
        double weight = index - lowerIndex;
        return sortedValues.get(lowerIndex) * (1.0d - weight) + sortedValues.get(upperIndex) * weight;
    }
}
