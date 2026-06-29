package com.aliasgar.postspublisher.exception;

public class TrackerParseException extends RuntimeException {

    public TrackerParseException(String message) {
        super(message);
    }

    public TrackerParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
