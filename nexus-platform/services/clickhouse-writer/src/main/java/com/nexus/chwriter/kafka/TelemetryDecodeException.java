package com.nexus.chwriter.kafka;

/** Raised when a raw Kafka payload decodes as neither protobuf nor JSON telemetry. */
public class TelemetryDecodeException extends RuntimeException {

    public TelemetryDecodeException(String message) {
        super(message);
    }

    public TelemetryDecodeException(String message, Throwable cause) {
        super(message, cause);
    }
}
