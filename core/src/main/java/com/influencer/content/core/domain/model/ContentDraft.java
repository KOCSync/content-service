package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;

import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code content_drafts}: bản nháp nội dung KOC nộp.
 *
 * <p>Mỗi lần nộp lại (sau revision) tạo row mới với {@code version} tăng dần —
 * lưu giữ toàn bộ lịch sử, không bao giờ xóa (BR-3.4).</p>
 *
 * <p>{@code campaignId} + {@code businessId} là bổ sung so với ERD:
 * campaignId phục vụ gate BR-3.2 (đối chiếu sample_shipment cùng campaign);
 * businessId là chủ chiến dịch đã xác minh để cô lập tenant (BR-8.3).
 * {@code taskId} để nullable — campaign-service (chủ tasks) chưa tồn tại.</p>
 */
public final class ContentDraft {

    private final UUID id;
    private final UUID campaignId;
    private final UUID taskId;
    private final UUID businessId;
    private final UUID kocId;
    private final int version;
    private String mediaUrl;
    private UUID uploadFileId;
    private DraftStatus status;
    private final Instant submittedAt;
    private String videoFilePath;
    private long videoFileSize;
    private UUID previousDraftId;
    private Instant videoLastActivityAt;
    private Instant videoDeleteAfter;
    private VideoRetentionReason videoRetentionReason;
    private Instant videoLegalHoldUntil;
    private String videoLegalHoldReason;
    /** Job lưu trữ đã xoá tệp bản nháp trên upload-service (null = tệp còn). */
    private Instant videoDeletedAt;

    private ContentDraft(UUID id, UUID campaignId, UUID taskId, UUID businessId, UUID kocId,
                         int version, String mediaUrl, DraftStatus status, Instant submittedAt,
                         String videoFilePath, long videoFileSize, UUID previousDraftId,
                         Instant videoLastActivityAt, Instant videoDeleteAfter,
                         VideoRetentionReason videoRetentionReason, Instant videoLegalHoldUntil,
                         String videoLegalHoldReason) {
        this.id = id;
        this.campaignId = campaignId;
        this.taskId = taskId;
        this.businessId = businessId;
        this.kocId = kocId;
        this.version = version;
        this.mediaUrl = mediaUrl;
        this.status = status;
        this.submittedAt = submittedAt;
        this.videoFilePath = videoFilePath;
        this.videoFileSize = videoFileSize;
        this.previousDraftId = previousDraftId;
        this.videoLastActivityAt = videoLastActivityAt;
        this.videoDeleteAfter = videoDeleteAfter;
        this.videoRetentionReason = videoRetentionReason;
        this.videoLegalHoldUntil = videoLegalHoldUntil;
        this.videoLegalHoldReason = videoLegalHoldReason;
    }

    /** Nộp mới — luôn bắt đầu ở SUBMITTED, version do use case cấp. */
    public static ContentDraft create(UUID campaignId, UUID taskId, UUID businessId, UUID kocId,
                                      int version, String mediaUrl, Instant now) {
        if (campaignId == null) {
            throw new BadRequestException("campaignId không được để trống");
        }
        if (kocId == null) {
            throw new BadRequestException("kocId không được để trống");
        }
        String url = mediaUrl == null ? null : mediaUrl.trim();
        if (url == null || url.isBlank()) {
            throw new BadRequestException("mediaUrl không được để trống");
        }
        if (version < 1) {
            throw new BadRequestException("version phải >= 1");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new ContentDraft(UUID.randomUUID(), campaignId, taskId, businessId, kocId,
                version, url, DraftStatus.SUBMITTED, nowRef, null, 0, null,
                nowRef, null, null, null, null);
    }

    /** Gửi lại một draft cần sửa; file/video cũ không được kế thừa. */
    public static ContentDraft resubmit(ContentDraft previous, int version, String mediaUrl, Instant now) {
        return resubmit(previous, previous == null ? null : previous.businessId, version, mediaUrl, now);
    }

    public static ContentDraft resubmit(ContentDraft previous, UUID businessId, int version,
                                       String mediaUrl, Instant now) {
        if (previous == null) {
            throw new BadRequestException("previous draft không được để trống");
        }
        ContentDraft draft = create(previous.campaignId, previous.taskId, businessId,
                previous.kocId, version, mediaUrl, now);
        draft.previousDraftId = previous.id;
        return draft;
    }

    /** Khôi phục từ persistence. */
    public static ContentDraft restore(UUID id, UUID campaignId, UUID taskId, UUID businessId, UUID kocId,
                                       int version, String mediaUrl, DraftStatus status, Instant submittedAt,
                                       String videoFilePath, long videoFileSize) {
        return restore(id, campaignId, taskId, businessId, kocId, version, mediaUrl, status,
                submittedAt, videoFilePath, videoFileSize, null);
    }

    public static ContentDraft restore(UUID id, UUID campaignId, UUID taskId, UUID businessId, UUID kocId,
                                       int version, String mediaUrl, DraftStatus status, Instant submittedAt,
                                       String videoFilePath, long videoFileSize, UUID previousDraftId) {
        return new ContentDraft(id, campaignId, taskId, businessId, kocId,
                version, mediaUrl, status, submittedAt, videoFilePath, videoFileSize, previousDraftId,
                submittedAt, null, null, null, null);
    }

    public static ContentDraft restore(UUID id, UUID campaignId, UUID taskId, UUID businessId, UUID kocId,
                                       int version, String mediaUrl, DraftStatus status, Instant submittedAt,
                                       String videoFilePath, long videoFileSize, UUID previousDraftId,
                                       Instant videoLastActivityAt, Instant videoDeleteAfter,
                                       VideoRetentionReason videoRetentionReason, Instant videoLegalHoldUntil,
                                       String videoLegalHoldReason) {
        return new ContentDraft(id, campaignId, taskId, businessId, kocId,
                version, mediaUrl, status, submittedAt, videoFilePath, videoFileSize, previousDraftId,
                videoLastActivityAt, videoDeleteAfter, videoRetentionReason,
                videoLegalHoldUntil, videoLegalHoldReason);
    }

    /** Business review: SUBMITTED → APPROVED / REVISION_REQUESTED (BR-3.3). */
    public void applyDecision(FeedbackDecision decision) {
        if (status != DraftStatus.SUBMITTED) {
            throw new ConflictException(
                    "Chỉ review được draft đang SUBMITTED (hiện tại: " + status + ")");
        }
        this.status = decision == FeedbackDecision.APPROVED
                ? DraftStatus.APPROVED : DraftStatus.REVISION_REQUESTED;
    }

    public UUID getUploadFileId() { return uploadFileId; }

    public void referenceUpload(UUID fileId) {
        this.uploadFileId = java.util.Objects.requireNonNull(fileId);
    }

    /**
     * KOC thay tệp của bản nháp đang chờ duyệt (cùng phiên bản). Đã duyệt / yêu cầu sửa thì phải nộp phiên bản mới.
     * Tệp cũ do upload-service xoá (event upload.file-replaced).
     */
    public void replaceUpload(UUID newFileId, String newMediaUrl) {
        if (status != DraftStatus.SUBMITTED) {
            throw new ConflictException("Chỉ thay tệp được khi bản nháp đang chờ duyệt — hãy nộp phiên bản mới");
        }
        this.uploadFileId = java.util.Objects.requireNonNull(newFileId);
        this.mediaUrl = newMediaUrl;
    }

    /** KOC upload video vào draft — chỉ upload được khi draft chưa APPROVED. */
    public void storeVideo(String filePath, long fileSize) {
        if (status == DraftStatus.APPROVED) {
            throw new ConflictException(
                    "Không thể upload video — draft đã được duyệt (APPROVED)");
        }
        this.videoFilePath = filePath;
        this.videoFileSize = fileSize;
    }

    public void recordVideoActivity(Instant occurredAt, java.time.Duration inactivityRetention) {
        Instant at = occurredAt == null ? Instant.now() : occurredAt;
        this.videoLastActivityAt = at;
        Instant inactivityDeadline = at.plus(inactivityRetention);
        if (videoRetentionReason == null || videoRetentionReason == VideoRetentionReason.INACTIVITY) {
            videoDeleteAfter = inactivityDeadline;
            videoRetentionReason = VideoRetentionReason.INACTIVITY;
        } else {
            scheduleVideoDeletion(inactivityDeadline, VideoRetentionReason.INACTIVITY);
        }
    }

    public void scheduleVideoDeletion(Instant deadline, VideoRetentionReason reason) {
        if (deadline != null && reason != null
                && (videoDeleteAfter == null || deadline.isBefore(videoDeleteAfter))) {
            videoDeleteAfter = deadline;
            videoRetentionReason = reason;
        }
    }

    public void placeVideoLegalHold(Instant until, String reason, Instant now) {
        Instant reference = now == null ? Instant.now() : now;
        if (until == null || !until.isAfter(reference)) {
            throw new BadRequestException("holdUntil phai o tuong lai");
        }
        if (reason == null || reason.trim().isBlank()) {
            throw new BadRequestException("reason khong duoc de trong");
        }
        videoLegalHoldUntil = until;
        videoLegalHoldReason = reason.trim();
    }

    public void clearVideoLegalHold() {
        videoLegalHoldUntil = null;
        videoLegalHoldReason = null;
    }

    /**
     * Job lưu trữ đã xoá tệp trên upload-service (Cloudinary). Idempotent: đã đánh dấu thì giữ mốc cũ.
     */
    public void markVideoDeleted(Instant at) {
        if (videoDeletedAt == null) {
            videoDeletedAt = java.util.Objects.requireNonNull(at, "at");
        }
    }

    public boolean isVideoDeleted() {
        return videoDeletedAt != null;
    }

    public Instant getVideoDeletedAt() {
        return videoDeletedAt;
    }

    /** Bản ghi cũ còn trỏ video trên pod (đã bỏ lưu trên pod, chỉ còn dữ liệu cũ)? */
    public boolean hasVideo() {
        return videoFilePath != null && !videoFilePath.isBlank();
    }

    public String getVideoFilePath() {
        return videoFilePath;
    }

    public long getVideoFileSize() {
        return videoFileSize;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public UUID getBusinessId() {
        return businessId;
    }

    public UUID getKocId() {
        return kocId;
    }

    public int getVersion() {
        return version;
    }

    public String getMediaUrl() {
        return mediaUrl;
    }

    public DraftStatus getStatus() {
        return status;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public UUID getPreviousDraftId() {
        return previousDraftId;
    }

    public Instant getVideoLastActivityAt() { return videoLastActivityAt; }
    public Instant getVideoDeleteAfter() { return videoDeleteAfter; }
    public VideoRetentionReason getVideoRetentionReason() { return videoRetentionReason; }
    public Instant getVideoLegalHoldUntil() { return videoLegalHoldUntil; }
    public String getVideoLegalHoldReason() { return videoLegalHoldReason; }
}
