package com.nexus.stream.metrics;

import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import org.apache.flink.streaming.api.functions.windowing.ProcessWindowFunction;
import org.apache.flink.streaming.api.windowing.windows.TimeWindow;
import org.apache.flink.util.Collector;

public final class MetricWindowFunction extends ProcessWindowFunction<
        MetricAccumulator,
        MetricAggregate,
        MetricWindowKey,
        TimeWindow> {

    private final String windowKind;

    public MetricWindowFunction(String windowKind) {
        this.windowKind = windowKind;
    }

    @Override
    public void process(
            MetricWindowKey key,
            Context context,
            Iterable<MetricAccumulator> elements,
            Collector<MetricAggregate> out
    ) {
        MetricAccumulator accumulator = elements.iterator().next();
        out.collect(MetricStatisticsCalculator.calculate(
                key,
                accumulator,
                windowKind,
                Instant.ofEpochMilli(context.window().getStart()),
                Instant.ofEpochMilli(context.window().getEnd())
        ));
    }
}
