package com.nexus.stream.metrics;

import com.nexus.shared.model.TelemetryEvent;
import org.apache.flink.api.common.functions.AggregateFunction;

public final class MetricAggregateFunction implements AggregateFunction<TelemetryEvent.MetricTelemetryEvent, MetricAccumulator, MetricAccumulator> {

    @Override
    public MetricAccumulator createAccumulator() {
        return new MetricAccumulator();
    }

    @Override
    public MetricAccumulator add(TelemetryEvent.MetricTelemetryEvent value, MetricAccumulator accumulator) {
        accumulator.add(value.value());
        return accumulator;
    }

    @Override
    public MetricAccumulator getResult(MetricAccumulator accumulator) {
        return accumulator;
    }

    @Override
    public MetricAccumulator merge(MetricAccumulator first, MetricAccumulator second) {
        first.merge(second);
        return first;
    }
}
