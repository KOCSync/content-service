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

    record SubmitCommand(UUID campaignId, UUID taskId, byte[] fileData, String filename, String contentType) {
    }

    /** Nộp draft qua upload-service: FE upload file lên Cloudinary trước, gửi fileId. */
    record SubmitFromUploadCommand(UUID campaignId, UUID taskId, UUID fileId) {
    }

    record ResubmitCommand(String mediaUrl) {
    }

    record ReviewCommand(FeedbackDecision decision, String comment) {
    }

    record DraftPreview(String url, String contentType, String fileName, long size) {
    }

    record UploadVideoCommand(String filename, String contentType, byte[] fileData) {
    }

    /** Token cấp cho presigned upload: client PUT trực tiếp lên storage rồi gọi complete. */
    record VideoUploadUrlToken(String uploadUrl, String objectPath, String contentType,
                               long maxBytes, long ttlSeconds) {
    }

    /** KOC nộp draft — chỉ khi campaign đã có shipment và KOC đã DELIVERED (BR-3.2). */
    ContentDraft submit(UUID callerUserId, SubmitCommand command);

    /** KOC nộp draft qua upload-service (Cloudinary). */
    ContentDraft submitFromUpload(UUID callerUserId, SubmitFromUploadCommand command);

    /** KOC gửi lại một draft REVISION_REQUESTED thành row/version mới có lineage. */
    ContentDraft resubmit(UUID callerUserId, UUID previousDraftId, ResubmitCommand command);

    /** Cấp presigned PUT URL (15 phút, Content-Type video/mp4) — client upload thẳng MinIO. */
    VideoUploadUrlToken presignVideoUploadUrl(UUID callerUserId, UUID draftId, String filename);

    /** Xác nhận presigned upload: HEAD (size/MIME) → magic bytes → ClamAV → ghi DB. */
    ContentDraft completeVideoUpload(UUID callerUserId, UUID draftId, String objectPath);

    /** KOC upload video vào draft — chỉ DRAFT status, ≤200MB, .mp4. */
    ContentDraft uploadVideo(UUID callerUserId, UUID draftId, String filename,
                             String contentType, byte[] fileData);

    /** KOC xoá video chủ động (chưa APPROVED) — xoá file trên storage + clear DB fields. */
    ContentDraft deleteVideo(UUID callerUserId, UUID draftId);

    /** Force xoá video (kể cả APPROVED) — internal/admin, GDPR right to erasure. */
    ContentDraft forceDeleteVideo(UUID draftId);

    /** Business review: APPROVED / REVISION_REQUESTED (kèm feedback row). */
    DraftFeedback review(UUID businessId, UUID reviewerUserId, UUID draftId, ReviewCommand command);

    /** KOC xem draft của mình; BUSINESS/ADMIN xem theo campaign (tenant BR-8.3). */
    List<ContentDraft> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId);

    ContentDraft getById(UUID businessId, UUID callerUserId, boolean isKoc, UUID draftId);

    /** Computes a fresh preview for an already authorized draft. */
    DraftPreview preview(ContentDraft draft);

    List<DraftFeedback> feedbacksOf(UUID businessId, UUID callerUserId, boolean isKoc, UUID draftId);
}
