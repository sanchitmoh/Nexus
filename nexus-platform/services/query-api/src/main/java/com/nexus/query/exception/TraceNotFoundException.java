package com.nexus.query.exception;

/**
 * Exception thrown when a requested trace is not found.
 */
public class TraceNotFoundException extends RuntimeException {
    
    public TraceNotFoundException(String message) {
        super(message);
    }
    
    public TraceNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
