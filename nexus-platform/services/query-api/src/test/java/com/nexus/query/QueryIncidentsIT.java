package com.nexus.query;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** The one thing worth testing: /incidents returns only the requesting tenant's rows. */
@Testcontainers
class QueryIncidentsIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    static QueryController controller;

    @BeforeAll
    static void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        ds.setDriverClassName("org.postgresql.Driver");
        JdbcTemplate pg = new JdbcTemplate(ds);
        pg.execute("CREATE TABLE incidents (incident_id UUID PRIMARY KEY, severity TEXT, state TEXT, "
                + "title TEXT, summary TEXT, opened_at TIMESTAMPTZ DEFAULT NOW(), detail JSONB)");
        pg.update("INSERT INTO incidents (incident_id, severity, state, title, detail) VALUES "
                + "(gen_random_uuid(), 'HIGH', 'OPEN', 'a', '{\"tenantId\":\"tenant-a\"}'::jsonb)");
        pg.update("INSERT INTO incidents (incident_id, severity, state, title, detail) VALUES "
                + "(gen_random_uuid(), 'LOW', 'OPEN', 'b', '{\"tenantId\":\"tenant-b\"}'::jsonb)");
        controller = new QueryController(pg, pg); // clickHouse arg unused by incidents()
    }

    @Test
    void incidentsAreScopedToTenant() {
        List<Map<String, Object>> a = controller.incidents("tenant-a", 100);
        assertThat(a).hasSize(1);
        assertThat(a.get(0)).containsEntry("title", "a");
    }
}
