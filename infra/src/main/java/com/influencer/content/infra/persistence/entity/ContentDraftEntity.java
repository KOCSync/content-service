package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.VideoRetentionReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * JPA entity khớp bảng {@code content_drafts} (Liquibase 003 + 014).
 * Timestamp = timestamp without time zone nên dùng LocalDateTime.
 */
@Entity
@Table(name = "content_drafts")
public class ContentDraftEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "task_id")
    private UUID taskId;

    @Column(name = "upload_file_id")
    private UUID uploadFileId;

    @Column(name = "business_id")
    private UUID businessId;

    @Column(name = "koc_id", nullable = false)
    private UUID kocId;

    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "media_url", nullable = false)
    private String mediaUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DraftStatus status;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "video_file_path", length = 500)
    private String videoFilePath;

    @Column(name = "video_file_size")
    private Long videoFileSize;

    @Column(name = "previous_draft_id", unique = true)
    private UUID previousDraftId;

    @Column(name = "video_last_activity_at")
    private LocalDateTime videoLastActivityAt;

    @Column(name = "video_delete_after")
    private LocalDateTime videoDeleteAfter;

    @Enumerated(EnumType.STRING)
    @Column(name = "video_retention_reason", length = 40)
    private VideoRetentionReason videoRetentionReason;

    @Column(name = "video_legal_hold_until")
    private LocalDateTime videoLegalHoldUntil;

    @Column(name = "video_legal_hold_reason", length = 1000)
    private String videoLegalHoldReason;

    @Column(name = "video_deleted_at")
    private LocalDateTime videoDeletedAt;

    protected ContentDraftEntity() {
    }

    public static ContentDraftEntity from(ContentDraft draft) {
        ContentDraftEntity entity = new ContentDraftEntity();
        entity.id = draft.getId();
        entity.campaignId = draft.getCampaignId();
        entity.taskId = draft.getTaskId();
        entity.uploadFileId = draft.getUploadFileId();
        entity.businessId = draft.getBusinessId();
        entity.kocId = draft.getKocId();
        entity.version = draft.getVersion();
        entity.mediaUrl = draft.getMediaUrl();
        entity.status = draft.getStatus();
        entity.submittedAt = toLocal(draft.getSubmittedAt());
        entity.videoFilePath = draft.getVideoFilePath();
        entity.videoFileSize = draft.getVideoFileSize() > 0 ? draft.getVideoFileSize() : null;
        entity.previousDraftId = draft.getPreviousDraftId();
        entity.videoLastActivityAt = toLocal(draft.getVideoLastActivityAt());
        entity.videoDeleteAfter = toLocal(draft.getVideoDeleteAfter());
        entity.videoRetentionReason = draft.getVideoRetentionReason();
        entity.videoLegalHoldUntil = toLocal(draft.getVideoLegalHoldUntil());
        entity.videoLegalHoldReason = draft.getVideoLegalHoldReason();
        entity.videoDeletedAt = toLocal(draft.getVideoDeletedAt());
        return entity;
    }

    /** Cập nhật entity đã nạp từ DB — review đổi status; video upload đổi path/size. */
    public void apply(ContentDraft draft) {
        this.status = draft.getStatus();
        this.mediaUrl = draft.getMediaUrl();
        if (draft.getUploadFileId() != null) {
            this.uploadFileId = draft.getUploadFileId();   // KOC thay tệp bản nháp đang chờ duyệt
        }
        this.videoFilePath = draft.getVideoFilePath();
        this.videoFileSize = draft.getVideoFileSize() > 0 ? draft.getVideoFileSize() : null;
        this.videoLastActivityAt = toLocal(draft.getVideoLastActivityAt());
        this.videoDeleteAfter = toLocal(draft.getVideoDeleteAfter());
        this.videoRetentionReason = draft.getVideoRetentionReason();
        this.videoLegalHoldUntil = toLocal(draft.getVideoLegalHoldUntil());
        this.videoLegalHoldReason = draft.getVideoLegalHoldReason();
        if (draft.getVideoDeletedAt() != null) {
            this.videoDeletedAt = toLocal(draft.getVideoDeletedAt());   // job lưu trữ đã xoá tệp, không mở lại
        }
    }

    public ContentDraft toDomain() {
        ContentDraft draft = ContentDraft.restore(id, campaignId, taskId, businessId, kocId, version, mediaUrl,
                status, submittedAt.toInstant(ZoneOffset.UTC),
                videoFilePath, videoFileSize == null ? 0 : videoFileSize, previousDraftId,
                toInstant(videoLastActivityAt), toInstant(videoDeleteAfter), videoRetentionReason,
                toInstant(videoLegalHoldUntil), videoLegalHoldReason);
        if (uploadFileId != null) {
            draft.referenceUpload(uploadFileId);
        }
        if (videoDeletedAt != null) {
            draft.markVideoDeleted(toInstant(videoDeletedAt));
        }
        return draft;
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static java.time.Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }
}
