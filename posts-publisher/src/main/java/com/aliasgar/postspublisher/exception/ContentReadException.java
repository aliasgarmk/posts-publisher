package com.aliasgar.postspublisher.exception;

public class ContentReadException extends RuntimeException {

    public ContentReadException(String message) {
        super(message);
    }

    public ContentReadException(String message, Throwable cause) {
        super(message, cause);
    }
}
