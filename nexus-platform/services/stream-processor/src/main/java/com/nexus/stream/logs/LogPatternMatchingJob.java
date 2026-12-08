package com.nexus.stream.logs;

import com.nexus.shared.model.DlqEnvelope;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.stream.config.StreamProcessorConfig;
import com.nexus.stream.config.StreamWatermarks;
import com.nexus.stream.kafka.JsonSerializationSchema;
import com.nexus.stream.kafka.NexusKafka;
import com.nexus.stream.kafka.ProtoSerializationSchema;
import com.nexus.stream.kafka.RawTelemetryRecord;
import java.time.Duration;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.datastream.SingleOutputStreamOperator;
import org.apache.flink.util.OutputTag;

public final class LogPatternMatchingJob {

    public static final OutputTag<TelemetryEvent.LogTelemetryEvent> LATE_LOGS =
            new OutputTag<>("late-logs") {};

    private LogPatternMatchingJob() {
    }

    public static void build(DataStream<RawTelemetryRecord> rawLogs, StreamProcessorConfig config) {
        SingleOutputStreamOperator<TelemetryEvent.LogTelemetryEvent> processedLogs = rawLogs
                .process(new LogValidationFunction())
                .name("validate-logs");
        DataStream<DlqEnvelope> dlq = processedLogs.getSideOutput(LogValidationFunction.DLQ_TAG);

        SingleOutputStreamOperator<TelemetryEvent.LogTelemetryEvent> logs = processedLogs
                .assignTimestampsAndWatermarks(StreamWatermarks.logs(config));

        PatternLibraryLoader loader = new RedisPatternLibraryLoader(
                config.redisHost(),
                config.redisPort(),
                config.logPatternRedisKey(),
                StaticPatternLibraryLoader.defaults().load()
        );

        SingleOutputStreamOperator<PatternMatchEvent> patternMatches = logs
                .sideOutputLateData(LATE_LOGS)
                .process(new LogPatternMatchFunction(loader, Duration.ofMinutes(1)))
                .name("aho-corasick-log-pattern-match");

        patternMatches.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.alertEventsTopic(),
                        new JsonSerializationSchema<>(),
                        "log-pattern-alert-events"
                ))
                .name("pattern-alert-events-sink");

        // Late data side output (>2s out of order) - captured from watermark processing
        DataStream<TelemetryEvent.LogTelemetryEvent> lateLogs = patternMatches.getSideOutput(LATE_LOGS);
        lateLogs.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        config.rawLogsLateTopic(),
                        new ProtoSerializationSchema<>(config.rawLogsLateTopic(), config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.TELEMETRY),
                        "raw-logs-late"
                ))
                .name("raw-logs-late-sink");

        dlq.sinkTo(NexusKafka.exactlyOnceSink(
                        config,
                        "raw.logs.dlq",
                        new ProtoSerializationSchema<>("raw.logs.dlq", config.schemaRegistryUrl(), ProtoSerializationSchema.Kind.DLQ),
                        "raw-logs-dlq"
                ))
                .name("raw-logs-dlq-sink");
    }
}
