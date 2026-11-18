package com.influencer.content.api.web.dto;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;

/** Response cấp presigned PUT URL — client PUT trực tiếp lên storage. */
public record DraftVideoUploadUrlResponse(
        String uploadUrl,
        String objectPath,
        String contentType,
        long maxBytes,
        long ttlSeconds) {

    public static DraftVideoUploadUrlResponse from(ManageDraftUseCase.VideoUploadUrlToken token) {
        return new DraftVideoUploadUrlResponse(token.uploadUrl(), token.objectPath(),
                token.contentType(), token.maxBytes(), token.ttlSeconds());
    }
}
