package com.nexus.schemacheck;

import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests each local schema against its registered subject via the Schema Registry compatibility
 * endpoint. The registry applies the subject's configured level (expected BACKWARD_TRANSITIVE);
 * this class only reports the verdict — the CLI decides the exit code.
 */
public class SchemaCompatibilityChecker {

    private static final int HTTP_NOT_FOUND = 404;

    private final SchemaRegistryClient client;

    public SchemaCompatibilityChecker(SchemaRegistryClient client) {
        this.client = client;
    }

    public List<CheckResult> check(List<SubjectSchema> subjects) {
        List<CheckResult> results = new ArrayList<>(subjects.size());
        for (SubjectSchema subjectSchema : subjects) {
            results.add(checkOne(subjectSchema));
        }
        return results;
    }

    private CheckResult checkOne(SubjectSchema subjectSchema) {
        String subject = subjectSchema.subject();
        try {
            boolean compatible = client.testCompatibility(subject, subjectSchema.schema());
            return compatible
                    ? new CheckResult(subject, CheckResult.Status.COMPATIBLE, "ok")
                    : new CheckResult(subject, CheckResult.Status.INCOMPATIBLE, "breaking change vs registered schema");
        } catch (RestClientException restError) {
            if (restError.getStatus() == HTTP_NOT_FOUND) {
                return new CheckResult(subject, CheckResult.Status.MISSING, "subject not registered");
            }
            return new CheckResult(subject, CheckResult.Status.ERROR, "registry error " + restError.getStatus());
        } catch (Exception unexpected) {
            return new CheckResult(subject, CheckResult.Status.ERROR, String.valueOf(unexpected.getMessage()));
        }
    }
}
