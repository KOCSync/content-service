package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;

import java.time.Instant;
import java.util.List;

/**
 * Retention policy cho draft video (GDPR — video chứa hình ảnh cá nhân KOC):
 * xoá video của draft APPROVED nộp trước cutoff, xoá file trên storage
 * (MinIO bucket draft-videos) rồi mới clear DB. Draft xoá file lỗi bị bỏ qua,
 * batch tiếp — lần run sau xử lý lại.
 */
public class DraftVideoCleanupService implements CleanupDraftVideosUseCase {

    private final DraftRepositoryPort drafts;
    private final FileStoragePort fileStorage;
    private final ContentAuditLogPort auditLog;

    public DraftVideoCleanupService(DraftRepositoryPort drafts, FileStoragePort fileStorage,
                                    ContentAuditLogPort auditLog) {
        this.drafts = drafts;
        this.fileStorage = fileStorage;
        this.auditLog = auditLog;
    }

    @Override
    public CleanupBatchResult cleanupNextBatch(Instant now, java.util.UUID lastId,
                                               int limit, boolean enforce) {
        List<ContentDraft> expired = drafts.findDueVideos(now, lastId, limit);
        int removed = 0;
        int failed = 0;
        java.util.ArrayList<CleanupFailure> failures = new java.util.ArrayList<>();
        java.util.UUID nextLastId = lastId;
        for (ContentDraft draft : expired) {
            nextLastId = draft.getId();
            if (!enforce) {
                continue;
            }
            try {
                fileStorage.delete(draft.getVideoFilePath());
            } catch (RuntimeException e) {
                // Không clear DB khi file chưa xoá được — lần sau run lại.
                failed++;
                failures.add(new CleanupFailure(draft.getId(),
                        e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                continue;
            }
            draft.clearVideoAnyStatus();
            drafts.save(draft);
            auditLog.append(ContentAuditLog.append(null, draft.getKocId(),
                    ContentAuditLog.ENTITY_DRAFT, draft.getId(),
                    ContentAuditEventType.DRAFT_VIDEO_CLEANUP, null, null, null,
                    ContentAuditLog.json("removed", "true"),
                    Instant.now()));
            removed++;
        }
        return new CleanupBatchResult(expired.size(), removed, failed, nextLastId,
                java.util.List.copyOf(failures));
    }
}
