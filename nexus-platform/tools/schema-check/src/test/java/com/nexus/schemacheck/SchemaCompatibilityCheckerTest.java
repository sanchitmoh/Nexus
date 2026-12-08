package com.nexus.schemacheck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaCompatibilityCheckerTest {

    private final List<SubjectSchema> subjects = NexusSchemas.defaultSubjects().subList(0, 1);
    private final String subject = subjects.get(0).subject();

    @Test
    void reportsCompatibleWhenRegistryAccepts() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(eq(subject), any(ParsedSchema.class))).thenReturn(true);

        List<CheckResult> results = new SchemaCompatibilityChecker(client).check(subjects);

        assertEquals(CheckResult.Status.COMPATIBLE, results.get(0).status());
    }

    @Test
    void reportsIncompatibleWhenRegistryRejects() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(eq(subject), any(ParsedSchema.class))).thenReturn(false);

        List<CheckResult> results = new SchemaCompatibilityChecker(client).check(subjects);

        assertEquals(CheckResult.Status.INCOMPATIBLE, results.get(0).status());
    }

    @Test
    void reportsMissingOn404() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(eq(subject), any(ParsedSchema.class)))
                .thenThrow(new RestClientException("not found", 404, 40401));

        List<CheckResult> results = new SchemaCompatibilityChecker(client).check(subjects);

        assertEquals(CheckResult.Status.MISSING, results.get(0).status());
    }
}
