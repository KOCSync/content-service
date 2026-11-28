package com.influencer.content.infra.upload;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Response của upload-service {@code GET /api/v1/internal/files/{fileId}/url} (SignedUrlResponse). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UploadSignedUrlResponse(String url, String expiresAt) {
}
