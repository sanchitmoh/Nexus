package com.nexus.query.exception;

/**
 * Exception thrown when a requested incident is not found.
 */
public class IncidentNotFoundException extends RuntimeException {
    
    public IncidentNotFoundException(String message) {
        super(message);
    }
    
    public IncidentNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
