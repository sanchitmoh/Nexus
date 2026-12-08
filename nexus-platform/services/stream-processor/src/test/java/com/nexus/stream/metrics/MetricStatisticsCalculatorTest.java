package com.nexus.stream.metrics;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MetricStatisticsCalculatorTest {

    @Test
    void calculatesWindowStatistics() {
        MetricAccumulator accumulator = new MetricAccumulator();
        List.of(10.0d, 20.0d, 30.0d, 40.0d, 100.0d).forEach(accumulator::add);
        MetricWindowKey key = new MetricWindowKey(
                "tenant-a",
                "checkout",
                "prod",
                "latency",
                "ms",
                Map.of("route", "/checkout")
        );

        MetricAggregate aggregate = MetricStatisticsCalculator.calculate(
                key,
                accumulator,
                "sliding_1m",
                Instant.EPOCH,
                Instant.EPOCH.plusSeconds(60)
        );

        assertThat(aggregate.sampleCount()).isEqualTo(5);
        assertThat(aggregate.average()).isEqualTo(40.0d);
        assertThat(aggregate.p50()).isEqualTo(30.0d);
        assertThat(aggregate.p95()).isEqualTo(88.0d);
        assertThat(aggregate.p99()).isEqualTo(97.6d);
        assertThat(aggregate.max()).isEqualTo(100.0d);
        assertThat(aggregate.ratePerSecond()).isEqualTo(3.3333333333333335d);
    }
}
