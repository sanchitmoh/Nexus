package com.nexus.stream.config;

import java.time.Duration;
import java.util.Map;

public record StreamProcessorConfig(
        String bootstrapServers,
        String schemaRegistryUrl,
        String rawTracesTopic,
        String rawMetricsTopic,
        String rawLogsTopic,
        String rawMetricsLateTopic,
        String rawTracesLateTopic,
        String rawLogsLateTopic,
        String metricsAggregatedTopic,
        String anomalyScoredTopic,
        String alertEventsTopic,
        String redisHost,
        int redisPort,
        String logPatternRedisKey,
        Duration watermarkOutOfOrderness,
        Duration idlePartitionTimeout,
        Duration checkpointInterval,
        Duration checkpointTimeout,
        String checkpointStorageUri,
        String savepointStorageUri
) {

    public static StreamProcessorConfig fromEnvironment() {
        return from(Map.copyOf(System.getenv()));
    }

    static StreamProcessorConfig from(Map<String, String> environment) {
        return new StreamProcessorConfig(
                value(environment, "KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
                value(environment, "SCHEMA_REGISTRY_URL", "http://localhost:8081"),
                value(environment, "NEXUS_TOPIC_RAW_TRACES", "raw.traces"),
                value(environment, "NEXUS_TOPIC_RAW_METRICS", "raw.metrics"),
                value(environment, "NEXUS_TOPIC_RAW_LOGS", "raw.logs"),
                value(environment, "NEXUS_TOPIC_RAW_METRICS_LATE", "raw.metrics.late"),
                value(environment, "NEXUS_TOPIC_RAW_TRACES_LATE", "raw.traces.late"),
                value(environment, "NEXUS_TOPIC_RAW_LOGS_LATE", "raw.logs.late"),
                value(environment, "NEXUS_TOPIC_METRICS_AGGREGATED", "metrics.aggregated"),
                value(environment, "NEXUS_TOPIC_ANOMALY_SCORED", "anomaly.scored"),
                value(environment, "NEXUS_TOPIC_ALERT_EVENTS", "alert.events"),
                value(environment, "REDIS_HOST", "localhost"),
                integer(environment, "REDIS_PORT", 6379),
                value(environment, "NEXUS_LOG_PATTERN_REDIS_KEY", "nexus:log-patterns"),
                duration(environment, "NEXUS_WATERMARK_OUT_OF_ORDERNESS", Duration.ofSeconds(2)),
                duration(environment, "NEXUS_IDLE_PARTITION_TIMEOUT", Duration.ofMinutes(1)),
                duration(environment, "NEXUS_CHECKPOINT_INTERVAL", Duration.ofSeconds(60)),
                duration(environment, "NEXUS_CHECKPOINT_TIMEOUT", Duration.ofSeconds(120)),
                value(environment, "NEXUS_FLINK_CHECKPOINTS_URI", "s3://nexus-flink-checkpoints/"),
                value(environment, "NEXUS_FLINK_SAVEPOINTS_URI", "s3://nexus-flink-savepoints/")
        );
    }

    private static String value(Map<String, String> environment, String key, String defaultValue) {
        String value = environment.get(key);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static Duration duration(Map<String, String> environment, String key, Duration defaultValue) {
        String value = environment.get(key);
        return value == null || value.isBlank() ? defaultValue : Duration.parse(value.trim());
    }

    private static int integer(Map<String, String> environment, String key, int defaultValue) {
        String value = environment.get(key);
        return value == null || value.isBlank() ? defaultValue : Integer.parseInt(value.trim());
    }
}
