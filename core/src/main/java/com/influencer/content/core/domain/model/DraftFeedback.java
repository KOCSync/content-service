package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code draft_feedbacks}: phản hồi của Business khi review draft.
 * BR-3.3 — bản nháp bị từ chối (revision_requested) phải kèm comment cụ thể.
 * BR-3.4 — lưu vĩnh viễn, không xóa.
 */
public final class DraftFeedback {

    private final UUID id;
    private final UUID draftId;
    private final UUID reviewerId;
    private final String comment;
    private final FeedbackDecision decision;
    private final Instant createdAt;

    private DraftFeedback(UUID id, UUID draftId, UUID reviewerId, String comment,
                          FeedbackDecision decision, Instant createdAt) {
        this.id = id;
        this.draftId = draftId;
        this.reviewerId = reviewerId;
        this.comment = comment;
        this.decision = decision;
        this.createdAt = createdAt;
    }

    public static DraftFeedback create(UUID draftId, UUID reviewerId, FeedbackDecision decision,
                                       String comment, Instant now) {
        String text = comment == null ? null : comment.trim();
        // BR-3.3 — từ chối bắt buộc có phản hồi cụ thể.
        if (decision == FeedbackDecision.REVISION_REQUESTED && (text == null || text.isBlank())) {
            throw new BadRequestException(
                    "BR-3.3: yêu cầu chỉnh sửa phải kèm comment cụ thể");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new DraftFeedback(UUID.randomUUID(), draftId, reviewerId,
                text == null || text.isBlank() ? null : text, decision, nowRef);
    }

    /** Khôi phục từ persistence. */
    public static DraftFeedback restore(UUID id, UUID draftId, UUID reviewerId, String comment,
                                        FeedbackDecision decision, Instant createdAt) {
        return new DraftFeedback(id, draftId, reviewerId, comment, decision, createdAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getDraftId() {
        return draftId;
    }

    public UUID getReviewerId() {
        return reviewerId;
    }

    public String getComment() {
        return comment;
    }

    public FeedbackDecision getDecision() {
        return decision;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
