package com.companion.common;

/** Raised when a raw event line cannot be parsed or violates the data contract. */
public final class InvalidEventException extends Exception {
    private final String reason;

    public InvalidEventException(String reason) {
        super(reason);
        this.reason = reason;
    }

    public InvalidEventException(String reason, Throwable cause) {
        super(reason, cause);
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }
}
