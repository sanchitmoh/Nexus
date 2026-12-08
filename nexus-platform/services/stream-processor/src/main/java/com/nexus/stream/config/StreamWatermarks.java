package com.nexus.stream.config;

import com.nexus.shared.model.TelemetryEvent;
import java.time.Duration;
import java.time.Instant;
import org.apache.flink.api.common.eventtime.SerializableTimestampAssigner;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;

public final class StreamWatermarks {

    private StreamWatermarks() {
    }

    public static WatermarkStrategy<TelemetryEvent.MetricTelemetryEvent> metrics(StreamProcessorConfig config) {
        return WatermarkStrategy
                .<TelemetryEvent.MetricTelemetryEvent>forBoundedOutOfOrderness(config.watermarkOutOfOrderness())
                .withTimestampAssigner((SerializableTimestampAssigner<TelemetryEvent.MetricTelemetryEvent>)
                        (event, timestamp) -> toEpochMillis(event.time()))
                .withIdleness(config.idlePartitionTimeout());
    }

    public static WatermarkStrategy<TelemetryEvent.SpanTelemetryEvent> spans(StreamProcessorConfig config) {
        return WatermarkStrategy
                .<TelemetryEvent.SpanTelemetryEvent>forBoundedOutOfOrderness(config.watermarkOutOfOrderness())
                .withTimestampAssigner((SerializableTimestampAssigner<TelemetryEvent.SpanTelemetryEvent>)
                        (event, timestamp) -> toEpochMillis(event.startTime()))
                .withIdleness(config.idlePartitionTimeout());
    }

    public static WatermarkStrategy<TelemetryEvent.LogTelemetryEvent> logs(StreamProcessorConfig config) {
        return WatermarkStrategy
                .<TelemetryEvent.LogTelemetryEvent>forBoundedOutOfOrderness(config.watermarkOutOfOrderness())
                .withTimestampAssigner((SerializableTimestampAssigner<TelemetryEvent.LogTelemetryEvent>)
                        (event, timestamp) -> toEpochMillis(event.time()))
                .withIdleness(config.idlePartitionTimeout());
    }

    private static long toEpochMillis(Instant instant) {
        return instant == null ? 0L : instant.toEpochMilli();
    }
}
