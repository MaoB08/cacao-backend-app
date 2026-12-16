package com.cacaoscan.backend.exception;

/**
 * Se lanza cuando un cliente supera el límite de solicitudes de un endpoint.
 */
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(long retryAfterSeconds) {
        super("demasiadas_solicitudes");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
