package com.influencer.content.infra.upload;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

/**
 * Response của upload-service {@code GET /api/v1/internal/files/{fileId}} (InternalFileResponse).
 * Tên trường bám theo upload-service; alias giữ tương thích tên cũ (filename, size, mime).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UploadFileResponse(
        @JsonAlias({"fileId", "id"}) UUID fileId,
        UUID ownerUserId,
        String purpose,
        String status,
        @JsonAlias({"originalFilename", "filename"}) String originalFilename,
        @JsonAlias({"contentType", "mime", "mimeType"}) String contentType,
        String format,
        @JsonAlias({"bytes", "size"}) Long bytes,
        Double durationSec,
        UUID campaignId,
        UUID taskId,
        String entityType,
        UUID entityId) {
}
