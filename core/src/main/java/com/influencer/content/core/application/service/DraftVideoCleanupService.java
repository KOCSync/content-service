package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import com.influencer.content.core.application.port.out.CampaignInternalStatusPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DisputeStatusPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.PostStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Luật lưu trữ video bản nháp (khôi phục job cũ đã gỡ khi bỏ lưu file trên pod, nay xoá qua upload-service).
 *
 * <p>Hạn xoá {@code video_delete_after} giữ nguyên cách tính cũ (sớm nhất trong các mốc):
 * hoạt động cuối + 90 ngày, bài đăng + 30 ngày, campaign kết thúc + 30 ngày, KOC xoá hồ sơ + 30 ngày.
 * Đến hạn vẫn GIỮ file nếu: legal hold còn hiệu lực; campaign chưa COMPLETED / CANCELLED; campaign còn khiếu nại
 * OPEN / IN_REVIEW; KOC còn bài đăng của campaign chưa qua xác minh cuối; hoặc không kiểm được (service lỗi).</p>
 *
 * <p>Xoá tệp trên upload-service trước rồi mới đánh dấu {@code video_deleted_at}: xoá lỗi thì không đánh dấu,
 * lượt sau thử lại. upload-service xoá idempotent nên chạy lại / nhiều pod cùng chạy không gây hại.</p>
 */
public class DraftVideoCleanupService implements CleanupDraftVideosUseCase {

    private static final System.Logger LOG = System.getLogger(DraftVideoCleanupService.class.getName());
    private static final Set<String> TERMINAL = Set.of("COMPLETED", "CANCELLED");

    private final DraftRepositoryPort drafts;
    private final PostRepositoryPort posts;
    private final FileUploadServicePort uploads;
    private final CampaignInternalStatusPort campaigns;
    private final DisputeStatusPort disputes;
    private final ContentAuditLogPort auditLog;

    public DraftVideoCleanupService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                                    FileUploadServicePort uploads, CampaignInternalStatusPort campaigns,
                                    DisputeStatusPort disputes, ContentAuditLogPort auditLog) {
        this.drafts = drafts;
        this.posts = posts;
        this.uploads = uploads;
        this.campaigns = campaigns;
        this.disputes = disputes;
        this.auditLog = auditLog;
    }

    @Override
    public CleanupBatchResult cleanupNextBatch(Instant now, UUID lastId, int limit, boolean enforce,
                                               Map<UUID, Optional<SkipReason>> campaignCache) {
        List<ContentDraft> due = drafts.findDueVideos(now, lastId, limit);
        int removed = 0;
        int wouldRemove = 0;
        int failed = 0;
        Map<SkipReason, Integer> skipped = new EnumMap<>(SkipReason.class);
        List<CleanupFailure> failures = new ArrayList<>();
        UUID nextLastId = lastId;
        for (ContentDraft draft : due) {
            nextLastId = draft.getId();
            SkipReason reason = holdReason(draft, now, campaignCache);
            UUID fileId = reason == null ? fileOf(draft) : null;
            if (reason == null && fileId == null) {
                reason = SkipReason.NO_FILE;
            }
            if (reason != null) {
                skipped.merge(reason, 1, Integer::sum);
                continue;
            }
            if (!enforce) {
                wouldRemove++;
                LOG.log(System.Logger.Level.INFO, "Video retention DRY_RUN: would delete draft_id={0}, file_id={1}",
                        draft.getId(), fileId);
                continue;
            }
            try {
                uploads.deleteDraftFile(fileId);
            } catch (RuntimeException e) {
                // Không đánh dấu khi tệp chưa xoá được — lượt sau chạy lại.
                failed++;
                skipped.merge(SkipReason.DELETE_FAILED, 1, Integer::sum);
                failures.add(new CleanupFailure(draft.getId(),
                        e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                continue;
            }
            draft.markVideoDeleted(now);
            drafts.save(draft);
            auditLog.append(ContentAuditLog.append(draft.getBusinessId(), draft.getKocId(),
                    ContentAuditLog.ENTITY_DRAFT, draft.getId(),
                    ContentAuditEventType.DRAFT_VIDEO_CLEANUP, null, null, null,
                    ContentAuditLog.json("fileId", fileId, "retentionReason",
                            draft.getVideoRetentionReason() == null ? null : draft.getVideoRetentionReason().name(),
                            "deleteAfter", draft.getVideoDeleteAfter()),
                    now));
            LOG.log(System.Logger.Level.INFO, "Video retention deleted draft_id={0}, file_id={1}, reason={2}",
                    draft.getId(), fileId, draft.getVideoRetentionReason());
            removed++;
        }
        return new CleanupBatchResult(due.size(), removed, wouldRemove, failed, nextLastId,
                Map.copyOf(skipped), List.copyOf(failures));
    }

    /** Lý do giữ file, null nếu được xoá. */
    private SkipReason holdReason(ContentDraft draft, Instant now, Map<UUID, Optional<SkipReason>> cache) {
        if (draft.getVideoLegalHoldUntil() != null && draft.getVideoLegalHoldUntil().isAfter(now)) {
            return SkipReason.LEGAL_HOLD;   // query đã lọc, kiểm lại cho chắc
        }
        Optional<SkipReason> campaign = cache.computeIfAbsent(draft.getCampaignId(), this::campaignHold);
        if (campaign.isPresent()) {
            return campaign.get();
        }
        boolean pendingFinalVerify = posts.findByCampaignIdAndKocId(draft.getCampaignId(), draft.getKocId())
                .stream()
                .anyMatch(p -> p.getStatus() != PostStatus.INVALID && p.getFinalVerifiedAt() == null);
        return pendingFinalVerify ? SkipReason.FINAL_VERIFY_PENDING : null;
    }

    private Optional<SkipReason> campaignHold(UUID campaignId) {
        String status;
        try {
            status = campaigns.requireStatus(campaignId);
        } catch (RuntimeException e) {
            // chưa cấu hình / lỗi mạng / 4xx-5xx kể cả 404 / phản hồi sai → không kiểm được, giữ file
            LOG.log(System.Logger.Level.WARNING, "Video retention: campaign status unavailable for {0}: {1}",
                    campaignId, e.getMessage());
            return Optional.of(SkipReason.CAMPAIGN_STATUS_UNAVAILABLE);
        }
        if (status == null || status.isBlank()) {
            return Optional.of(SkipReason.CAMPAIGN_STATUS_UNAVAILABLE);
        }
        if (!TERMINAL.contains(status.trim().toUpperCase(Locale.ROOT))) {
            return Optional.of(SkipReason.CAMPAIGN_RUNNING);
        }
        try {
            return disputes.hasActiveDispute(campaignId) ? Optional.of(SkipReason.DISPUTE_OPEN) : Optional.empty();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Video retention: dispute status unavailable for {0}: {1}",
                    campaignId, e.getMessage());
            return Optional.of(SkipReason.DISPUTE_STATUS_UNAVAILABLE);
        }
    }

    private UUID fileOf(ContentDraft draft) {
        return draft.getUploadFileId() != null ? draft.getUploadFileId()
                : uploads.legacyFileId(draft.getMediaUrl()).orElse(null);
    }
}
