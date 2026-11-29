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

    Optional<UUID> legacyFileId(String mediaUrl);
}
