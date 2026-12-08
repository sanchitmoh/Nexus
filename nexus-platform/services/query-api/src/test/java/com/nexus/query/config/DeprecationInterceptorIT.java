package com.nexus.query.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test for DeprecationInterceptor to verify deprecation headers on v1 endpoints.
 */
@WebMvcTest
class DeprecationInterceptorIT {

    @Autowired
    private MockMvc mockMvc;

    @MockBean(name = "clickHouseJdbc")
    private JdbcTemplate clickHouseJdbc;

    @MockBean(name = "postgresJdbc")
    private JdbcTemplate postgresJdbc;

    @Test
    void v1TracesEndpoint_shouldIncludeDeprecationHeaders() throws Exception {
        // Mock the JDBC response
        when(clickHouseJdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/traces")
                        .header("X-Tenant-Id", "test-tenant"))
                .andExpect(status().isOk())
                .andExpect(header().string("Deprecation", "true"))
                .andExpect(header().string("Sunset", "Sat, 01 Jul 2027 00:00:00 GMT"))
                .andExpect(header().exists("Link"))
                .andExpect(header().string("Link", "</api/v2/traces>; rel=\"successor-version\""))
                .andExpect(header().exists("Warning"))
                .andExpect(header().string("Warning", 
                    "299 - \"API v1 is deprecated and will be removed on Sat, 01 Jul 2027 00:00:00 GMT. " +
                    "Please migrate to v2. See documentation at https://nexus.observer/docs/migration\""));
    }

    @Test
    void v1IncidentsEndpoint_shouldIncludeDeprecationHeaders() throws Exception {
        // Mock the JDBC response
        when(postgresJdbc.queryForList(anyString(), anyString(), anyInt()))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/incidents")
                        .header("X-Tenant-Id", "test-tenant"))
                .andExpect(status().isOk())
                .andExpect(header().string("Deprecation", "true"))
                .andExpect(header().string("Sunset", "Sat, 01 Jul 2027 00:00:00 GMT"))
                .andExpect(header().exists("Link"))
                .andExpect(header().string("Link", "</api/v2/incidents>; rel=\"successor-version\""))
                .andExpect(header().exists("Warning"));
    }
}
