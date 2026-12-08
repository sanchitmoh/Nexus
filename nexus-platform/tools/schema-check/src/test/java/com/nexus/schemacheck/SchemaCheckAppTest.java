package com.nexus.schemacheck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaCheckAppTest {

    private final List<SubjectSchema> subjects = NexusSchemas.defaultSubjects();

    @Test
    void knownSubjectsCoverEveryProducedTopicValue() {
        assertEquals(7, subjects.size());
        subjects.forEach(s -> {
            if (s.schema() == null) {
                throw new AssertionError("null schema for " + s.subject());
            }
        });
    }

    @Test
    void exitZeroWhenAllCompatible() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(any(String.class), any(ParsedSchema.class))).thenReturn(true);

        assertEquals(0, appFor().run(new SchemaCompatibilityChecker(client), subjects));
    }

    @Test
    void exitOneWhenAnyIncompatible() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(any(String.class), any(ParsedSchema.class))).thenReturn(false);

        assertEquals(1, appFor().run(new SchemaCompatibilityChecker(client), subjects));
    }

    @Test
    void missingSubjectPassesUnlessFailOnMissing() throws Exception {
        SchemaRegistryClient client = mock(SchemaRegistryClient.class);
        when(client.testCompatibility(any(String.class), any(ParsedSchema.class)))
                .thenThrow(new RestClientException("not found", 404, 40401));

        assertEquals(0, appFor().run(new SchemaCompatibilityChecker(client), subjects));

        SchemaCheckApp strict = appFor();
        strict.failOnMissing = true;
        assertEquals(1, strict.run(new SchemaCompatibilityChecker(client), subjects));
    }

    private static SchemaCheckApp appFor() {
        return new SchemaCheckApp();
    }
}
