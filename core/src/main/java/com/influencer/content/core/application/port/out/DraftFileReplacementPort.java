package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentDraft;

import java.time.Instant;
import java.util.UUID;

/**
 * Ghi bản nháp đã thay tệp + outbox event {@code upload.file-replaced} trong CÙNG 1 transaction.
 * Publisher đẩy Kafka; upload-service xoá tệp cũ (DB + Cloudinary) sau khi kiểm cùng chủ / cùng bản nháp / cùng purpose.
 */
public interface DraftFileReplacementPort {

    /** entityType / entityId: như lúc gắn tệp vào bản nháp (CONTENT_DRAFT + draftId). ownerUserId: chủ cả hai tệp. */
    record FileReplacedEvent(UUID eventId, UUID oldFileId, UUID newFileId, String entityType, UUID entityId,
                             UUID ownerUserId, Instant occurredAt) {
    }

    ContentDraft saveWithEvent(ContentDraft draft, FileReplacedEvent event);
}
