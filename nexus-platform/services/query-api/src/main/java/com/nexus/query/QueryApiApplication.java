package com.nexus.query;

import javax.sql.DataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Read-only API fronting two stores: ClickHouse (telemetry) and Postgres (incidents).
 * Two datasources, one JdbcTemplate each — no DTOs, endpoints return query rows directly.
 */
// ponytail: exclude default single-datasource autoconfig; we wire both explicitly below.
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
public class QueryApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(QueryApiApplication.class, args);
    }

    @Bean
    @ConfigurationProperties("nexus.clickhouse")
    DataSource clickHouseDataSource() {
        return DataSourceBuilder.create().build();
    }

    @Bean
    @ConfigurationProperties("nexus.postgres")
    DataSource postgresDataSource() {
        return DataSourceBuilder.create().build();
    }

    @Bean
    JdbcTemplate clickHouseJdbc(DataSource clickHouseDataSource) {
        return new JdbcTemplate(clickHouseDataSource);
    }

    @Bean
    JdbcTemplate postgresJdbc(DataSource postgresDataSource) {
        return new JdbcTemplate(postgresDataSource);
    }
}
