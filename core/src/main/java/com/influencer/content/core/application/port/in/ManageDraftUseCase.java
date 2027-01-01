package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.core.domain.model.FeedbackDecision;

import java.util.List;
import java.util.UUID;

/**
 * FR — Bản nháp nội dung: KOC nộp (gate BR-3.2), Business review (BR-3.3),
 * lưu trữ toàn bộ lịch sử không xóa (BR-3.4).
 */
public interface ManageDraftUseCase {

    /** Nộp draft qua upload-service: FE upload file lên Cloudinary trước, gửi fileId. */
    record SubmitFromUploadCommand(UUID campaignId, UUID taskId, UUID fileId) {
    }

    record ResubmitCommand(String mediaUrl) {
    }

    record ReviewCommand(FeedbackDecision decision, String comment) {
    }

    record DraftPreview(String url, String contentType, String fileName, long size) {
    }

    /** KOC nộp draft qua upload-service (Cloudinary). */
    ContentDraft submitFromUpload(UUID callerUserId, SubmitFromUploadCommand command);

    /** KOC gửi lại một draft REVISION_REQUESTED thành row/version mới có lineage. */
    ContentDraft resubmit(UUID callerUserId, UUID previousDraftId, ResubmitCommand command);

    /** Business review: APPROVED / REVISION_REQUESTED (kèm feedback row). */
    DraftFeedback review(UUID businessId, UUID reviewerUserId, UUID draftId, ReviewCommand command);

    /** KOC xem draft của mình; BUSINESS/ADMIN xem theo campaign (tenant BR-8.3). */
    List<ContentDraft> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId);

    ContentDraft getById(UUID businessId, UUID callerUserId, boolean isKoc, UUID draftId);

    /** Computes a fresh preview for an already authorized draft. */
    DraftPreview preview(ContentDraft draft);

    List<DraftFeedback> feedbacksOf(UUID businessId, UUID callerUserId, boolean isKoc, UUID draftId);
}
