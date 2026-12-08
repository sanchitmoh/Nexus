package com.nexus.stream.metrics;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.stream.config.StreamProcessorConfig;
import com.nexus.stream.config.StreamWatermarks;
import com.nexus.stream.kafka.JsonSerializationSchema;
import com.nexus.stream.kafka.NexusKafka;
import com.nexus.stream.kafka.ProtoSerializationSchema;
import com.nexus.stream.kafka.RawTelemetryRecord;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.datastream.SingleOutputStreamOperator;
import org.apache.flink.streaming.api.windowing.assigners.SlidingEventTimeWindows;
import org.apache.flink.streaming.api.windowing.assigners.TumblingEventTimeWindows;
import org.apache.flink.streaming.api.windowing.time.Time;
import org.apache.flink.util.OutputTag;

public final class MetricAggregationJob {

    public static final OutputTag<TelemetryEvent.MetricTelemetryEvent> LATE_METRICS =
            new OutputTag<>("late-metrics") {};

    private MetricAggregationJob() {
    }

    public static void build(DataStream<RawTelemetryRecord> rawMetrics, StreamProcessorConfig config) {
        SingleOutputStreamOperator<TelemetryEvent.MetricTelemetryEvent> processedMetrics = rawMetrics
                .process(new MetricValidationFunction())
                .name("validate-metrics");
        DataStream<DlqEnvelope> dlq = processedMetrics.getSideOutput(MetricValidationFunction.DLQ_TAG);

        SingleOutputStreamOperator<TelemetryEvent.MetricTelemetryEvent> validatedMetrics = processedMetrics
                .assignTimestampsAndWatermarks(StreamWatermarks.metrics(config));

        SingleOutputStreamOperator<MetricAggregate> oneMinute = window(validatedMetrics, "sliding_1m", Time.minutes(1), Time.seconds(10));
        SingleOutputStreamOperator<MetricAggregate> fiveMinute = window(validatedMetrics, "sliding_5m", Time.minutes(5), Time.minutes(1));
        SingleOutputStreamOperator<MetricAggregate> oneHour = window(validatedMetrics, "sliding_1h", Time.hours(1), Time.minutes(5));
        SingleOutputStreamOperator<MetricAggregate> slo = validatedMetrics
                .keyBy(MetricWindowKey::from)
                .window(TumblingEventTimeWindows.of(Time.minutes(1)))
                .sideOutputLateData(LATE_METRICS)
                .aggregate(new MetricAggregateFunction(), new MetricWindowFunction("slo_tumbling_1m"))
                .name("metric-slo-tumbling-1m");

        oneMinute.union(fiveMinute, oneHour, slo)
                .sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.metricsAggregatedTopic(),
                        new JsonSerializationSchema<>(),
                        "metrics-aggregated"
                ))
                .name("metrics-aggregated-sink");

        DataStream<TelemetryEvent.MetricTelemetryEvent> lateMetrics = oneMinute.getSideOutput(LATE_METRICS)
                .union(
                        fiveMinute.getSideOutput(LATE_METRICS),
                        oneHour.getSideOutput(LATE_METRICS),
                        slo.getSideOutput(LATE_METRICS)
                );
        lateMetrics
                .sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.rawMetricsLateTopic(),
                        new ProtoSerializationSchema<>(config.rawMetricsLateTopic(), config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.TELEMETRY),
                        "raw-metrics-late"
                ))
                .name("raw-metrics-late-sink");

        dlq.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        "raw.metrics.dlq",
                        new ProtoSerializationSchema<>("raw.metrics.dlq", config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.DLQ),
                        "raw-metrics-dlq"
                ))
                .name("raw-metrics-dlq-sink");
    }

    private static SingleOutputStreamOperator<MetricAggregate> window(
            DataStream<TelemetryEvent.MetricTelemetryEvent> metrics,
            String windowKind,
            Time windowSize,
            Time slide
    ) {
        return metrics
                .keyBy(MetricWindowKey::from)
                .window(SlidingEventTimeWindows.of(windowSize, slide))
                .sideOutputLateData(LATE_METRICS)
                .aggregate(new MetricAggregateFunction(), new MetricWindowFunction(windowKind))
                .name("metric-" + windowKind);
    }
}
