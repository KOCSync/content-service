package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ContentDraft;

import java.util.UUID;

/**
 * KOC thay tệp của bản nháp đang chờ duyệt (ghi đè, giữ nguyên phiên bản). Tệp mới phải đã upload + complete trên
 * upload-service, cùng loại với tệp cũ (video thay video, ảnh thay ảnh). Tệp cũ bị xoá qua event upload.file-replaced.
 */
public interface ReplaceDraftFileUseCase {

    ContentDraft replaceFile(UUID callerUserId, UUID draftId, UUID newFileId);
}
