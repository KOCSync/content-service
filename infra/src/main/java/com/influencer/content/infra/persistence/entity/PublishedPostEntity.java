package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PermanentFailureReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** JPA entity khớp bảng {@code published_posts} (Liquibase 005 tạo). */
@Entity
@Table(name = "published_posts")
public class PublishedPostEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "draft_id", nullable = false)
    private UUID draftId;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "business_id")
    private UUID businessId;

    @Column(name = "koc_id", nullable = false)
    private UUID kocId;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false)
    private PlatformType platform;

    /** A5 — nghĩa vụ đăng bài liên kết (nullable). */
    @Column(name = "obligation_id")
    private UUID obligationId;

    @Column(name = "post_url")
    private String postUrl;

    /** BIZ-5 — URL attribution ?ref=koc_{kocId}_{campaignId}. */
    @Column(name = "tracking_url")
    private String trackingUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PostStatus status;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    /** BIZ-5 — thời điểm final-verify TikTok API thành công. */
    @Column(name = "final_verified_at")
    private LocalDateTime finalVerifiedAt;

    @Column(name = "external_post_id")
    private String externalPostId;

    @Column(name = "last_verified_at")
    private LocalDateTime lastVerifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_failure_reason")
    private PermanentFailureReason verificationFailureReason;

    /** Bản sao số liệu mới nhất — đọc trực tiếp cho Business, độc lập snapshot history. */
    @Column(name = "latest_view_count")
    private Integer latestViewCount;

    @Column(name = "latest_like_count")
    private Integer latestLikeCount;

    @Column(name = "latest_comment_count")
    private Integer latestCommentCount;

    @Column(name = "latest_share_count")
    private Integer latestShareCount;

    @Column(name = "latest_engagement_rate")
    private java.math.BigDecimal latestEngagementRate;

    @Column(name = "latest_fetched_at")
    private LocalDateTime latestFetchedAt;

    protected PublishedPostEntity() {
    }

    public static PublishedPostEntity from(PublishedPost post) {
        PublishedPostEntity entity = new PublishedPostEntity();
        entity.id = post.getId();
        entity.draftId = post.getDraftId();
        entity.campaignId = post.getCampaignId();
        entity.businessId = post.getBusinessId();
        entity.kocId = post.getKocId();
        entity.platform = post.getPlatform();
        entity.obligationId = post.getObligationId();
        entity.postUrl = post.getPostUrl();
        entity.trackingUrl = post.getTrackingUrl();
        entity.status = post.getStatus();
        entity.publishedAt = toLocal(post.getPublishedAt());
        entity.finalVerifiedAt = toLocal(post.getFinalVerifiedAt());
        entity.externalPostId = post.getExternalPostId();
        entity.lastVerifiedAt = toLocal(post.getLastVerifiedAt());
        entity.verificationFailureReason = post.getVerificationFailureReason();
        entity.latestViewCount = post.getLatestViewCount();
        entity.latestLikeCount = post.getLatestLikeCount();
        entity.latestCommentCount = post.getLatestCommentCount();
        entity.latestShareCount = post.getLatestShareCount();
        entity.latestEngagementRate = post.getLatestEngagementRate();
        entity.latestFetchedAt = toLocal(post.getLatestFetchedAt());
        return entity;
    }

    /** Cập nhật entity đã nạp — check/confirmPublish đổi status + postUrl + tracking + finalVerify. */
    public void apply(PublishedPost post) {
        this.postUrl = post.getPostUrl();
        this.trackingUrl = post.getTrackingUrl();
        this.status = post.getStatus();
        if (post.getPublishedAt() != null) {
            this.publishedAt = toLocal(post.getPublishedAt());
        }
        this.finalVerifiedAt = toLocal(post.getFinalVerifiedAt());
        this.externalPostId = post.getExternalPostId();
        this.lastVerifiedAt = toLocal(post.getLastVerifiedAt());
        this.verificationFailureReason = post.getVerificationFailureReason();
        this.latestViewCount = post.getLatestViewCount();
        this.latestLikeCount = post.getLatestLikeCount();
        this.latestCommentCount = post.getLatestCommentCount();
        this.latestShareCount = post.getLatestShareCount();
        this.latestEngagementRate = post.getLatestEngagementRate();
        this.latestFetchedAt = toLocal(post.getLatestFetchedAt());
    }

    public PublishedPost toDomain() {
        return PublishedPost.restore(id, draftId, campaignId, businessId, kocId, platform,
                obligationId, postUrl, trackingUrl, status,
                publishedAt == null ? null : publishedAt.toInstant(ZoneOffset.UTC),
                finalVerifiedAt == null ? null : finalVerifiedAt.toInstant(ZoneOffset.UTC),
                externalPostId,
                lastVerifiedAt == null ? null : lastVerifiedAt.toInstant(ZoneOffset.UTC),
                verificationFailureReason,
                latestViewCount, latestLikeCount, latestCommentCount, latestShareCount,
                latestEngagementRate,
                latestFetchedAt == null ? null : latestFetchedAt.toInstant(ZoneOffset.UTC));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /** Cập nhật riêng bản sao số liệu mới nhất (dùng trong transaction ghi snapshot). */
    public void applyLatestMetrics(Integer viewCount, Integer likeCount, Integer commentCount,
                                   Integer shareCount, java.math.BigDecimal engagementRate,
                                   LocalDateTime fetchedAt) {
        this.latestViewCount = viewCount;
        this.latestLikeCount = likeCount;
        this.latestCommentCount = commentCount;
        this.latestShareCount = shareCount;
        this.latestEngagementRate = engagementRate;
        this.latestFetchedAt = fetchedAt;
    }

    public UUID getId() {
        return id;
    }
}
