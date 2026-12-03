package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface YouTubeQueuePort {
    record Job(UUID id, UUID draftId, UUID campaignId, UUID userId, UUID kocId, UUID accountId,
               UUID postId, YouTubeGatewayPort.Settings settings, long size, String fingerprint,
               String status, String sessionUrl, long offset, String videoId, int failures,
               Instant nextAttemptAt, String error, UUID lease, Instant createdAt, Instant updatedAt) {
        @Override public String toString() { return "YouTubeJob[id=" + id + ", status=" + status + "]"; }
    }
    Optional<Job> findByDraft(UUID draftId);
    Optional<Job> findByPost(UUID postId);
    boolean enqueue(Job job);
    Optional<Job> claim(Instant now);
    boolean progress(Job claimed, String status, String session, long offset, String videoId,
                     int failures, Instant next, String error, Instant now);
    boolean retry(UUID id, UUID kocId, Instant now);
}
