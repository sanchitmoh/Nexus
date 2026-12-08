package com.nexus.stream.anomaly;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.AnomalyScoredEvent;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.stream.config.StreamProcessorConfig;
import com.nexus.stream.config.StreamWatermarks;
import com.nexus.stream.kafka.NexusKafka;
import com.nexus.stream.kafka.ProtoSerializationSchema;
import com.nexus.stream.kafka.RawTelemetryRecord;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.datastream.SingleOutputStreamOperator;
import org.apache.flink.util.OutputTag;

public final class AnomalyScoringJob {

    public static final OutputTag<TelemetryEvent.SpanTelemetryEvent> LATE_SPANS =
            new OutputTag<>("late-spans") {};

    private AnomalyScoringJob() {
    }

    public static void build(DataStream<RawTelemetryRecord> rawSpans, StreamProcessorConfig config) {
        SingleOutputStreamOperator<TelemetryEvent.SpanTelemetryEvent> processedSpans = rawSpans
                .process(new SpanValidationFunction())
                .name("validate-spans");
        DataStream<DlqEnvelope> dlq = processedSpans.getSideOutput(SpanValidationFunction.DLQ_TAG);

        SingleOutputStreamOperator<TelemetryEvent.SpanTelemetryEvent> spans = processedSpans
                .assignTimestampsAndWatermarks(StreamWatermarks.spans(config));

        SingleOutputStreamOperator<AnomalyScoredEvent> anomalies = spans
                .keyBy(SpanAnomalyKey::from)
                .sideOutputLateData(LATE_SPANS)
                .process(new AnomalyScoringFunction(AnomalyThresholds.defaults()))
                .name("rolling-zscore-anomaly-scoring");

        anomalies.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.anomalyScoredTopic(),
                        new ProtoSerializationSchema<>(config.anomalyScoredTopic(), config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.ANOMALY),
                        "anomaly-scored"
                ))
                .name("anomaly-scored-sink");

        // Late data side output (>2s out of order) - captured from watermark processing
        DataStream<TelemetryEvent.SpanTelemetryEvent> lateSpans = anomalies.getSideOutput(LATE_SPANS);
        lateSpans.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.rawTracesLateTopic(),
                        new ProtoSerializationSchema<>(config.rawTracesLateTopic(), config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.TELEMETRY),
                        "raw-traces-late"
                ))
                .name("raw-traces-late-sink");

        dlq.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        "raw.traces.dlq",
                        new ProtoSerializationSchema<>("raw.traces.dlq", config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.DLQ),
                        "raw-traces-dlq"
                ))
                .name("raw-traces-dlq-sink");
    }
}
