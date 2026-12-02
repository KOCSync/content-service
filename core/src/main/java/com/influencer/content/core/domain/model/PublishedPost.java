package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.service.SsrfValidator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code published_posts}: bài đã đăng lên MXH.
 * BR-4.1 — chỉ được publish draft đã APPROVED.
 * BR-4.3 — post INVALID trả về KOC chỉnh sửa, không tính hoàn thành.
 *
 * <p>{@code campaignId} + {@code businessId} là bổ sung so với ERD
 * (suy từ draft — cùng lý do với content_drafts: BR-8.3 + lọc theo campaign).</p>
 */
public final class PublishedPost {

    private final UUID id;
    private final UUID draftId;
    private final UUID campaignId;
    private final UUID businessId;
    private final UUID kocId;
    private final PlatformType platform;
    /** A5 — nghĩa vụ đăng bài liên kết (nullable cho post ngoài luồng shipment). */
    private final UUID obligationId;
    private String postUrl;
    /** BIZ-5 — URL có tham số ref=koc_{kocId}_{campaignId} để business đo attribution. */
    private String trackingUrl;
    private PostStatus status;
    private Instant publishedAt;
    /** BIZ-5 — thời điểm final-verify (re-verify TikTok API sau chiến dịch) thành công. */
    private Instant finalVerifiedAt;
    private String externalPostId;
    private Instant lastVerifiedAt;
    private PermanentFailureReason verificationFailureReason;

    /** Bản sao số liệu mới nhất (view/like/comment/share) — đọc trực tiếp cho Business,
     *  độc lập với lịch sử post_performance_snapshots (có thể bị cleanup). */
    private Integer latestViewCount;
    private Integer latestLikeCount;
    private Integer latestCommentCount;
    private Integer latestShareCount;
    private BigDecimal latestEngagementRate;
    private Instant latestFetchedAt;

    private PublishedPost(UUID id, UUID draftId, UUID campaignId, UUID businessId, UUID kocId,
                          PlatformType platform, UUID obligationId, String postUrl,
                          String trackingUrl, PostStatus status, Instant publishedAt,
                          Instant finalVerifiedAt, String externalPostId, Instant lastVerifiedAt,
                          PermanentFailureReason verificationFailureReason,
                          Integer latestViewCount, Integer latestLikeCount, Integer latestCommentCount,
                          Integer latestShareCount, BigDecimal latestEngagementRate, Instant latestFetchedAt) {
        this.id = id;
        this.draftId = draftId;
        this.campaignId = campaignId;
        this.businessId = businessId;
        this.kocId = kocId;
        this.platform = platform;
        this.obligationId = obligationId;
        this.postUrl = postUrl;
        this.trackingUrl = trackingUrl;
        this.status = status;
        this.publishedAt = publishedAt;
        this.finalVerifiedAt = finalVerifiedAt;
        this.externalPostId = externalPostId;
        this.lastVerifiedAt = lastVerifiedAt;
        this.verificationFailureReason = verificationFailureReason;
        this.latestViewCount = latestViewCount;
        this.latestLikeCount = latestLikeCount;
        this.latestCommentCount = latestCommentCount;
        this.latestShareCount = latestShareCount;
        this.latestEngagementRate = latestEngagementRate;
        this.latestFetchedAt = latestFetchedAt;
    }

    public static PublishedPost create(UUID draftId, UUID campaignId, UUID businessId, UUID kocId,
                                       PlatformType platform, UUID obligationId, Instant now) {
        if (draftId == null || kocId == null || platform == null) {
            throw new BadRequestException("draftId, kocId, platform không được để trống");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new PublishedPost(UUID.randomUUID(), draftId, campaignId, businessId, kocId,
                platform, obligationId, null, null, PostStatus.PENDING_CHECK, nowRef, null,
                null, null, null, null, null, null, null, null, null);
    }

    public static PublishedPost restore(UUID id, UUID draftId, UUID campaignId, UUID businessId,
                                        UUID kocId, PlatformType platform, UUID obligationId,
                                        String postUrl, String trackingUrl, PostStatus status,
                                        Instant publishedAt, Instant finalVerifiedAt) {
        return new PublishedPost(id, draftId, campaignId, businessId, kocId, platform,
                obligationId, postUrl, trackingUrl, status, publishedAt, finalVerifiedAt,
                null, null, null, null, null, null, null, null, null);
    }

    public static PublishedPost restore(UUID id, UUID draftId, UUID campaignId, UUID businessId,
                                        UUID kocId, PlatformType platform, UUID obligationId,
                                        String postUrl, String trackingUrl, PostStatus status,
                                        Instant publishedAt, Instant finalVerifiedAt,
                                        String externalPostId, Instant lastVerifiedAt,
                                        PermanentFailureReason verificationFailureReason) {
        return new PublishedPost(id, draftId, campaignId, businessId, kocId, platform,
                obligationId, postUrl, trackingUrl, status, publishedAt, finalVerifiedAt,
                externalPostId, lastVerifiedAt, verificationFailureReason,
                null, null, null, null, null, null);
    }

    public static PublishedPost restore(UUID id, UUID draftId, UUID campaignId, UUID businessId,
                                        UUID kocId, PlatformType platform, UUID obligationId,
                                        String postUrl, String trackingUrl, PostStatus status,
                                        Instant publishedAt, Instant finalVerifiedAt,
                                        String externalPostId, Instant lastVerifiedAt,
                                        PermanentFailureReason verificationFailureReason,
                                        Integer latestViewCount, Integer latestLikeCount,
                                        Integer latestCommentCount, Integer latestShareCount,
                                        BigDecimal latestEngagementRate, Instant latestFetchedAt) {
        return new PublishedPost(id, draftId, campaignId, businessId, kocId, platform,
                obligationId, postUrl, trackingUrl, status, publishedAt, finalVerifiedAt,
                externalPostId, lastVerifiedAt, verificationFailureReason,
                latestViewCount, latestLikeCount, latestCommentCount, latestShareCount,
                latestEngagementRate, latestFetchedAt);
    }

    /**
     * Ghi kết quả compliance (BR-4.3): chỉ từ PENDING_CHECK;
     * mọi check PASS → VERIFIED, có ít nhất 1 FAIL → INVALID.
     */
    public void markChecked(PostStatus next) {
        if (status != PostStatus.PENDING_CHECK) {
            throw new ConflictException(
                    "Chỉ check compliance cho post đang PENDING_CHECK (hiện tại: " + status + ")");
        }
        if (next != PostStatus.VERIFIED && next != PostStatus.INVALID) {
            throw new BadRequestException("Kết quả compliance phải là VERIFIED hoặc INVALID");
        }
        this.status = next;
    }

    /** BR-4.3 — KOC chỉnh sửa và đăng lại bài INVALID (chưa có URL, chờ check lại). */
    public void republish(Instant now) {
        if (status != PostStatus.INVALID) {
            throw new ConflictException("Chỉ đăng lại được post đang INVALID (hiện tại: " + status + ")");
        }
        this.postUrl = null;
        this.trackingUrl = null;
        this.finalVerifiedAt = null;
        this.externalPostId = null;
        this.lastVerifiedAt = null;
        this.verificationFailureReason = null;
        this.publishedAt = now == null ? Instant.now() : now;
        this.status = PostStatus.PENDING_CHECK;
    }

    /**
     * KOC xác nhận đã đăng bài lên MXH thật — chỉ gọi được khi post VERIFIED.
     * Ghi postUrl + trackingUrl (BIZ-5: {@code ?ref=koc_{kocId}_{campaignId}}) +
     * thời điểm publish thật (BR-4.1).
     */
    public void confirmPublish(String postUrl, Instant now) {
        confirmPublish(postUrl, null, now);
    }

    public void confirmPublish(String postUrl, String externalPostId, Instant now) {
        if (status != PostStatus.VERIFIED) {
            throw new ConflictException(
                    "Chỉ confirm publish cho post VERIFIED (hiện tại: " + status + ")");
        }
        if (postUrl == null || postUrl.trim().isBlank()) {
            throw new BadRequestException("postUrl không được để trống khi confirm publish");
        }
        // Chống SSRF (A6) — chặn IP nội bộ/metadata, buộc https + domain MXH.
        SsrfValidator.validate(postUrl);
        this.postUrl = postUrl.trim();
        this.trackingUrl = buildTrackingUrl(this.postUrl);
        this.publishedAt = now == null ? Instant.now() : now;
        this.externalPostId = externalPostId;
        this.lastVerifiedAt = this.publishedAt;
        this.verificationFailureReason = null;
    }

    private String buildTrackingUrl(String url) {
        if (campaignId == null) {
            return null;
        }
        String sep = url.contains("?") ? "&" : "?";
        return url + sep + "ref=koc_" + kocId + "_" + campaignId;
    }

    /**
     * BIZ-5 — final-verify ĐẠT sau chiến dịch (re-verify qua platform API):
     * ghi finalVerifiedAt, status giữ VERIFIED (hiệu suất dưới ngưỡng KPI
     * KHÔNG INVALID — KPI là đầu vào tính tiền ở PostPerformanceSnapshot).
     * Xoá verificationFailureReason cũ (nếu có).
     */
    public void markFinalVerified(Instant now) {
        if (status != PostStatus.VERIFIED) {
            throw new ConflictException(
                    "Chỉ final-verify post đang VERIFIED (hiện tại: " + status + ")");
        }
        if (postUrl == null || postUrl.isBlank()) {
            throw new ConflictException("Post chưa confirmPublish (thiếu postUrl) — không thể final-verify");
        }
        Instant verifiedAt = now == null ? Instant.now() : now;
        this.finalVerifiedAt = verifiedAt;
        this.lastVerifiedAt = verifiedAt;
        this.verificationFailureReason = null;
    }

    /**
     * R9 — lỗi XÁC ĐỊNH khi xác minh: VERIFIED → INVALID (bài bị xoá, sai chủ,
     * URL hỏng, tài khoản unlink). Lý do persist vào verification_failure_reason
     * (CHECK constraint changeset 018/025). Lý do TẠM THỜI không được truyền —
     * compiler chặn nhờ enum riêng; lỗi tạm thời dùng
     * {@link #markVerificationUnavailable(Instant)} (không đổi trạng thái).
     */
    public void markVerificationFailed(PermanentFailureReason reason, Instant now) {
        if (status != PostStatus.VERIFIED) {
            throw new ConflictException("Chỉ invalidate post VERIFIED (hiện tại: " + status + ")");
        }
        this.status = PostStatus.INVALID;
        this.finalVerifiedAt = null;
        this.verificationFailureReason = reason;
        this.lastVerifiedAt = now == null ? Instant.now() : now;
    }

    /**
     * R9 — lỗi TẠM THỜI khi xác minh (API unavailable/timeout, catalog outage,
     * token hết hạn): KHÔNG đổi trạng thái, KHÔNG set verificationFailureReason
     * (lý do tạm thời chỉ nằm trong audit log). Chỉ cập nhật lastVerifiedAt —
     * lần xác minh sau có thể thành công.
     */
    public void markVerificationUnavailable(Instant now) {
        if (status != PostStatus.VERIFIED) {
            throw new ConflictException(
                    "Chỉ ghi lỗi tạm thời cho post VERIFIED (hiện tại: " + status + ")");
        }
        this.lastVerifiedAt = now == null ? Instant.now() : now;
    }

    public void markReverified(String externalPostId, Instant now) {
        if (status != PostStatus.VERIFIED) {
            throw new ConflictException("Chỉ reverify post VERIFIED");
        }
        if (externalPostId != null) {
            this.externalPostId = externalPostId;
        }
        this.lastVerifiedAt = now == null ? Instant.now() : now;
        this.verificationFailureReason = null;
    }

    /**
     * Ghi đè bản sao số liệu mới nhất trên published_posts (view/like/comment/share + time).
     * Gọi sau khi đã lưu snapshot tương ứng — cùng transaction để không lệch nhau.
     * {@code engagementRate} null khi platform không trả đủ stats.
     */
    public void updateLatestMetrics(Integer viewCount, Integer likeCount, Integer commentCount,
                                    Integer shareCount, BigDecimal engagementRate, Instant now) {
        this.latestViewCount = viewCount;
        this.latestLikeCount = likeCount;
        this.latestCommentCount = commentCount;
        this.latestShareCount = shareCount;
        this.latestEngagementRate = engagementRate;
        this.latestFetchedAt = now == null ? Instant.now() : now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getDraftId() {
        return draftId;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getBusinessId() {
        return businessId;
    }

    public UUID getKocId() {
        return kocId;
    }

    public PlatformType getPlatform() {
        return platform;
    }

    public UUID getObligationId() {
        return obligationId;
    }

    public String getPostUrl() {
        return postUrl;
    }

    public String getTrackingUrl() {
        return trackingUrl;
    }

    public PostStatus getStatus() {
        return status;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Instant getFinalVerifiedAt() {
        return finalVerifiedAt;
    }

    public String getExternalPostId() { return externalPostId; }

    public Instant getLastVerifiedAt() { return lastVerifiedAt; }

    public PermanentFailureReason getVerificationFailureReason() { return verificationFailureReason; }

    public Integer getLatestViewCount() { return latestViewCount; }

    public Integer getLatestLikeCount() { return latestLikeCount; }

    public Integer getLatestCommentCount() { return latestCommentCount; }

    public Integer getLatestShareCount() { return latestShareCount; }

    public BigDecimal getLatestEngagementRate() { return latestEngagementRate; }

    public Instant getLatestFetchedAt() { return latestFetchedAt; }
}
