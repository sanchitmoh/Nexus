package com.nexus.chwriter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Consumes raw telemetry (traces/metrics/logs) from Kafka and batch-inserts it into
 * ClickHouse — the missing durable sink that backs the {@code ingest-e2e} contract test.
 */
@SpringBootApplication
public class ClickHouseWriterApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClickHouseWriterApplication.class, args);
    }
}
