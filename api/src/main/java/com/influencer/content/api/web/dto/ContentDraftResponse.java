package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.ContentDraft;

import java.time.Instant;
import java.util.UUID;

/** Response bản nháp nội dung (content_drafts). */
public record ContentDraftResponse(
        UUID id,
        UUID campaignId,
        UUID taskId,
        UUID previousDraftId,
        UUID kocId,
        int version,
        String mediaUrl,
        String status,
        Instant submittedAt,
        String videoFileUrl,
        long videoFileSize) {

    public static ContentDraftResponse from(ContentDraft draft) {
        return new ContentDraftResponse(
                draft.getId(),
                draft.getCampaignId(),
                draft.getTaskId(),
                draft.getPreviousDraftId(),
                draft.getKocId(),
                draft.getVersion(),
                draft.getMediaUrl(),
                draft.getStatus().name(),
                draft.getSubmittedAt(),
                null, 0);
    }

    public static ContentDraftResponse from(ContentDraft draft, String videoFileUrl) {
        return new ContentDraftResponse(
                draft.getId(),
                draft.getCampaignId(),
                draft.getTaskId(),
                draft.getPreviousDraftId(),
                draft.getKocId(),
                draft.getVersion(),
                draft.getMediaUrl(),
                draft.getStatus().name(),
                draft.getSubmittedAt(),
                videoFileUrl, draft.getVideoFileSize());
    }
}
