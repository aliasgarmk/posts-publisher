package com.aliasgar.postspublisher.exception;

public class PublishException extends RuntimeException {

    private final int httpStatus;

    public PublishException(String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
