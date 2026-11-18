package com.influencer.content.core.domain.exception;

/** Network, timeout, or upstream 5xx failure exposed as HTTP 503. */
public class VerificationTemporarilyUnavailableException extends RuntimeException {
    public VerificationTemporarilyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
