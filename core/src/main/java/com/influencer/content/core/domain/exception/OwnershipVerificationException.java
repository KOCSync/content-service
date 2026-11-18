package com.influencer.content.core.domain.exception;

import com.influencer.content.core.domain.model.PermanentFailureReason;

/** Deterministic verification failure exposed as HTTP 422. */
public class OwnershipVerificationException extends RuntimeException {
    private final PermanentFailureReason reason;

    public OwnershipVerificationException(PermanentFailureReason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public PermanentFailureReason getReason() {
        return reason;
    }
}
