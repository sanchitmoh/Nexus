package com.nexus.stream.anomaly;

import com.nexus.shared.model.AnomalyScoredEvent;
import com.nexus.shared.model.TelemetryEvent;
import java.time.Instant;
import java.util.Map;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.functions.KeyedProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;

public final class AnomalyScoringFunction extends KeyedProcessFunction<SpanAnomalyKey, TelemetryEvent.SpanTelemetryEvent, AnomalyScoredEvent> {

    private final AnomalyThresholds thresholds;
    private final OutputTag<TelemetryEvent.SpanTelemetryEvent> lateOutputTag;
    private transient ValueState<RollingBaseline> baselineState;

    public AnomalyScoringFunction(AnomalyThresholds thresholds) {
        this(thresholds, null);
    }

    public AnomalyScoringFunction(
            AnomalyThresholds thresholds,
            OutputTag<TelemetryEvent.SpanTelemetryEvent> lateOutputTag
    ) {
        this.thresholds = thresholds;
        this.lateOutputTag = lateOutputTag;
    }

    @Override
    public void open(Configuration parameters) {
        baselineState = getRuntimeContext().getState(new ValueStateDescriptor<>(
                "rolling-span-baseline",
                RollingBaseline.class
        ));
    }

    @Override
    public void processElement(
            TelemetryEvent.SpanTelemetryEvent span,
            Context context,
            Collector<AnomalyScoredEvent> out
    ) throws Exception {
        Long eventTime = context.timestamp();
        long currentWatermark = context.timerService().currentWatermark();
        if (lateOutputTag != null && eventTime != null && currentWatermark > Long.MIN_VALUE && eventTime < currentWatermark) {
            context.output(lateOutputTag, span);
            return;
        }

        RollingBaseline baseline = baselineState.value();
        if (baseline == null) {
            baseline = RollingBaseline.empty();
        }

        double valueMillis = span.durationNanos() / 1_000_000.0d;
        String metricName = "span.duration";
        double zScore = ZScoreCalculator.zScore(valueMillis, baseline);
        boolean errorSpan = span.statusCode() == TelemetryEvent.StatusCode.ERROR;
        boolean anomalous = thresholds.anomalous(metricName, zScore) || errorSpan;

        baselineState.update(baseline.add(valueMillis));

        if (anomalous) {
            out.collect(new AnomalyScoredEvent(
                    span.tenantId(),
                    span.serviceName(),
                    "anom-" + span.eventId(),
                    span.routeKey(),
                    Instant.now(),
                    span.eventId(),
                    Math.abs(zScore),
                    "rolling-zscore-v1",
                    reason(metricName, zScore, thresholds.threshold(metricName), errorSpan),
                    span,
                    Map.of(
                            "metric", metricName,
                            "operation", span.operationName(),
                            "threshold_sigma", Double.toString(thresholds.threshold(metricName)),
                            "duration_ms", Double.toString(valueMillis)
                    )
            ));
        }
    }

    private String reason(String metricName, double zScore, double threshold, boolean errorSpan) {
        if (errorSpan) {
            return "span error status";
        }
        return metricName + " z-score " + zScore + " breached " + threshold + "σ";
    }
}
