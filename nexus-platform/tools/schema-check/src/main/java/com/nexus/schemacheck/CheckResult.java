package com.nexus.schemacheck;

/** Outcome of testing one local schema against its Schema Registry subject. */
public record CheckResult(String subject, Status status, String detail) {

    public enum Status {
        /** Local schema is BACKWARD_TRANSITIVE-compatible with the registered version. */
        COMPATIBLE,
        /** Registry rejected the local schema — a breaking change. */
        INCOMPATIBLE,
        /** Subject not yet registered. */
        MISSING,
        /** Could not reach the registry or another unexpected error. */
        ERROR
    }

    public boolean compatible() {
        return status == Status.COMPATIBLE;
    }
}
