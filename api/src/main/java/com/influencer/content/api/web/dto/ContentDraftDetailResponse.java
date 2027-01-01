package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.DraftFeedback;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response draft chi tiết — kèm toàn bộ feedback (BR-3.4 lưu trữ) + preview file trên upload-service.
 * {@code videoFileUrl}/{@code videoFileSize} giữ cho tương thích client cũ, luôn null/0.
 */
public record ContentDraftDetailResponse(
        UUID id,
        UUID campaignId,
        UUID taskId,
        UUID previousDraftId,
        UUID kocId,
        int version,
        String mediaUrl,
        String status,
        Instant submittedAt,
        List<FeedbackResponse> feedbacks,
        String videoFileUrl,
        long videoFileSize,
        PreviewResponse preview) {

    public record PreviewResponse(String url, String contentType, String fileName, long size) {
    }

    public record FeedbackResponse(UUID id, UUID reviewerId, String decision,
                                   String comment, Instant createdAt) {

        public static FeedbackResponse from(DraftFeedback feedback) {
            return new FeedbackResponse(
                    feedback.getId(),
                    feedback.getReviewerId(),
                    feedback.getDecision().name(),
                    feedback.getComment(),
                    feedback.getCreatedAt());
        }
    }
}
