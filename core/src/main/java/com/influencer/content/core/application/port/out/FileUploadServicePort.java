package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentDraft;

import java.util.Optional;
import java.util.UUID;

public interface FileUploadServicePort {

    record UploadedFileInfo(UUID id, String url, String filename, String contentType, long size, String purpose) {
    }

    UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId);

    void retainDraftFile(UUID fileId, ContentDraft draft);

    UploadedFileInfo previewDraftFile(UUID fileId, ContentDraft draft);

    /**
     * Link ký cho AI kiểm tra bản nháp (koc-scoring tải về, có thể thử lại sau vài phút) — hạn dài hơn link xem trước.
     * Kiểm chủ / campaign / task như previewDraftFile.
     */
    default UploadedFileInfo aiReviewDraftFile(UUID fileId, ContentDraft draft) {
        return previewDraftFile(fileId, draft);
    }

    Optional<UUID> legacyFileId(String mediaUrl);
}
