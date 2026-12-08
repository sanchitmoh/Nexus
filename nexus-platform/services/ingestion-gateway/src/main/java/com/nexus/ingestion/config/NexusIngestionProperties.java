package com.nexus.ingestion.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus")
public class NexusIngestionProperties {

    private final Grpc grpc = new Grpc();
    private final Redis redis = new Redis();
    private final RateLimit rateLimit = new RateLimit();
    private final Bloom bloom = new Bloom();
    private final Kafka kafka = new Kafka();
    private final ClickHouse clickHouse = new ClickHouse();

    @Getter
    @Setter
    public static class Grpc {
        private boolean enabled = true;

        @Min(1)
        @Max(65535)
        private int port = 4317;
    }

    @Getter
    @Setter
    public static class Redis {
        private String host = "localhost";
        private int port = 6379;
        private String username = "";
        private String password = "";
        private boolean ssl;
        private Duration timeout = Duration.ofSeconds(2);
    }

    @Getter
    @Setter
    public static class RateLimit {
        @Min(1)
        private int defaultRps = 10_000;

        @Min(1)
        private int burstMultiplier = 2;

        private Duration keyTtl = Duration.ofMinutes(2);

        private Map<String, Integer> overrides = new HashMap<>();
    }

    @Getter
    @Setter
    public static class Bloom {
        @Min(1)
        private long expectedInsertions = 1_000_000L;

        private double fpp = 0.001d;

        private Duration rotationInterval = Duration.ofHours(12);

        private String rotationRedisKey = "ingestion:bloom:rotation";
    }

    @Getter
    @Setter
    public static class Kafka {
        private String schemaRegistryUrl = "http://localhost:8081";
        private boolean autoRegisterSchemas = true;
        private final Topics topics = new Topics();
        private final Routing routing = new Routing();
    }

    @Getter
    @Setter
    public static class Topics {
        private String traces = "raw.traces";
        private String metrics = "raw.metrics";
        private String logs = "raw.logs";
        private String alerts = "raw.alerts";
        private String tracesDlq = "raw.traces.dlq";
        private String metricsDlq = "raw.metrics.dlq";
        private String logsDlq = "raw.logs.dlq";
        private String alertsDlq = "raw.alerts.dlq";
    }

    @Getter
    @Setter
    public static class Routing {
        private int tracesPartitions = 128;
        private int metricsPartitions = 64;
        private int logsPartitions = 64;
        private int alertsPartitions = 32;
        private int tracesDlqPartitions = 16;
        private int metricsDlqPartitions = 8;
        private int logsDlqPartitions = 8;
        private int alertsDlqPartitions = 8;
    }

    @Getter
    @Setter
    public static class ClickHouse {
        private String jdbcUrl = "jdbc:clickhouse://localhost:8123/nexus";
    }
}
