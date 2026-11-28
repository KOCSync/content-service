package com.influencer.content.core.application.port.out;

import java.util.UUID;

public interface FileUploadServicePort {

record UploadedFileInfo(UUID id, String url, String filename, String contentType, long size, String purpose) {
}

    UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId);
}