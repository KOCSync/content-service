package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Reservation must be committed before invoking the non-idempotent provider API. */
public interface TikTokAttemptPort {
    record Attempt(UUID id, UUID draftId, UUID campaignId, UUID kocId, UUID socialAccountId,
                   String status, String publishId, Instant createdAt, Instant updatedAt) { }
    boolean reserve(Attempt attempt);
    boolean replaceUncertain(UUID previousAttemptId, Attempt attempt);
    Optional<Attempt> findByDraftId(UUID draftId);
    boolean setSubmitted(UUID id, String publishId, Instant now);
    boolean markUncertain(UUID id, Instant now);
    boolean releaseReservation(UUID id);
}
