package com.nexus.schemacheck;

import io.confluent.kafka.schemaregistry.ParsedSchema;

/** A Schema Registry subject paired with the local schema that should stay compatible with it. */
public record SubjectSchema(String subject, ParsedSchema schema) {
}
