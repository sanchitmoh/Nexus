package com.nexus.shared.testutils;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.clickhouse.ClickHouseContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.utility.DockerImageName;

public final class NexusPlatformContainers {

    private static final DockerImageName KAFKA_IMAGE = DockerImageName.parse("confluentinc/cp-kafka:7.7.2");
    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");
    private static final DockerImageName CLICKHOUSE_IMAGE = DockerImageName.parse("clickhouse/clickhouse-server:24.12");
    private static final DockerImageName REDIS_IMAGE = DockerImageName.parse("redis:7-alpine");

    public static final ConfluentKafkaContainer KAFKA = new ConfluentKafkaContainer(KAFKA_IMAGE);
    public static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(POSTGRES_IMAGE)
            .withDatabaseName("nexus")
            .withUsername("nexus")
            .withPassword("nexus_dev");
    // Provision an explicit user: the image reliably creates a non-default user via the
    // CLICKHOUSE_USER/PASSWORD env, whereas "default"+empty-password fails auth on 24.12.
    public static final ClickHouseContainer CLICKHOUSE = new ClickHouseContainer(CLICKHOUSE_IMAGE)
            .withUsername("nexus")
            .withPassword("nexus_dev");
    public static final GenericContainer<?> REDIS = new GenericContainer<>(REDIS_IMAGE)
            .withExposedPorts(6379);

    private static volatile boolean started;

    private NexusPlatformContainers() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }

        KAFKA.start();
        POSTGRES.start();
        CLICKHOUSE.start();
        REDIS.start();
        started = true;
    }

    public static void registerProperties(DynamicPropertyRegistry registry) {
        start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("nexus.redis.host", REDIS::getHost);
        registry.add("nexus.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("nexus.clickhouse.jdbc-url", CLICKHOUSE::getJdbcUrl);
    }
}
