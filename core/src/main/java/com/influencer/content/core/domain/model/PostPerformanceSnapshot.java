package com.influencer.content.core.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Chống gian lận KOC tầng 2 — snapshot hiệu suất bài đăng lúc final-verify:
 * view/like/comment/share bất đồng không. Lưu lịch sử append-only để
 * doanh nghiệp chứng minh lý do KOC đánh INVALID bằng số liệu.
 */
public class PostPerformanceSnapshot {
    public enum SnapshotType { DAILY, FINAL_VERIFY, MANUAL_REFRESH }
    public enum AnomalyStatus { NORMAL, REVIEW }

    private final UUID id;
    private final UUID postId;
    private final UUID kocId;
    private final UUID campaignId;
    private final Integer viewCount;
    private final Integer likeCount;
    private final Integer commentCount;
    private final Integer shareCount;
    /** (like + comment + share) / view * 100 — null khi platform không trả stats. */
    private final BigDecimal engagementRate;
    /** Bài vẫn pass final-verify (keyword + engagement ngưỡng) không. */
    private final Boolean passed;
    private final SnapshotType snapshotType;
    private final BigDecimal likeRate;
    private final BigDecimal commentRate;
    private final BigDecimal shareRate;
    private final AnomalyStatus anomalyStatus;
    private final String anomalyReasons;
    private final Instant checkedAt;

    private PostPerformanceSnapshot(UUID id, UUID postId, UUID kocId, UUID campaignId,
                                    Integer viewCount, Integer likeCount, Integer commentCount,
                                    Integer shareCount, BigDecimal engagementRate, Boolean passed,
                                    SnapshotType snapshotType, BigDecimal likeRate, BigDecimal commentRate,
                                    BigDecimal shareRate, AnomalyStatus anomalyStatus, String anomalyReasons,
                                    Instant checkedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.postId = Objects.requireNonNull(postId, "postId");
        this.kocId = kocId;
        this.campaignId = campaignId;
        this.viewCount = viewCount;
        this.likeCount = likeCount;
        this.commentCount = commentCount;
        this.shareCount = shareCount;
        this.engagementRate = engagementRate;
        this.passed = passed;
        this.snapshotType = snapshotType;
        this.likeRate = likeRate;
        this.commentRate = commentRate;
        this.shareRate = shareRate;
        this.anomalyStatus = anomalyStatus;
        this.anomalyReasons = anomalyReasons;
        this.checkedAt = Objects.requireNonNull(checkedAt, "checkedAt");
    }

    public static PostPerformanceSnapshot create(UUID postId, UUID kocId, UUID campaignId,
                                                 Integer viewCount, Integer likeCount,
                                                 Integer commentCount, Integer shareCount,
                                                 boolean passed, Instant now) {
        Objects.requireNonNull(now, "now");
        return new PostPerformanceSnapshot(UUID.randomUUID(), postId, kocId, campaignId,
                viewCount, likeCount, commentCount, shareCount,
                engagementRateOf(viewCount, likeCount, commentCount, shareCount),
                passed, SnapshotType.FINAL_VERIFY, rateOf(viewCount, likeCount), rateOf(viewCount, commentCount),
                rateOf(viewCount, shareCount), AnomalyStatus.NORMAL, null, now);
    }

    public static PostPerformanceSnapshot createDaily(UUID postId, UUID kocId, UUID campaignId,
            Integer views, Integer likes, Integer comments, Integer shares,
            AnomalyStatus anomalyStatus, String anomalyReasons, Instant now) {
        return new PostPerformanceSnapshot(UUID.randomUUID(),postId,kocId,campaignId,views,likes,comments,shares,
                engagementRateOf(views,likes,comments,shares),null,SnapshotType.DAILY,rateOf(views,likes),
                rateOf(views,comments),rateOf(views,shares),anomalyStatus,anomalyReasons,now);
    }

    /** Snapshot do người dùng yêu cầu làm mới (không đổi trạng thái post). */
    public static PostPerformanceSnapshot createManualRefresh(UUID postId, UUID kocId, UUID campaignId,
            Integer views, Integer likes, Integer comments, Integer shares, Instant now) {
        Objects.requireNonNull(now, "now");
        return new PostPerformanceSnapshot(UUID.randomUUID(), postId, kocId, campaignId, views, likes, comments,
                shares, engagementRateOf(views, likes, comments, shares), null, SnapshotType.MANUAL_REFRESH,
                rateOf(views, likes), rateOf(views, comments), rateOf(views, shares), AnomalyStatus.NORMAL, null, now);
    }

    /** Dựng lại từ persistence — giữ nguyên id/snapshot đã lưu. */
    public static PostPerformanceSnapshot restore(UUID id, UUID postId, UUID kocId, UUID campaignId,
                                                  Integer viewCount, Integer likeCount,
                                                  Integer commentCount, Integer shareCount,
                                                  BigDecimal engagementRate, Boolean passed,
                                                  Instant checkedAt) {
        return new PostPerformanceSnapshot(id, postId, kocId, campaignId, viewCount, likeCount,
                commentCount, shareCount, engagementRate, passed, SnapshotType.FINAL_VERIFY,
                rateOf(viewCount,likeCount),rateOf(viewCount,commentCount),rateOf(viewCount,shareCount),
                AnomalyStatus.NORMAL,null,checkedAt);
    }

    public static PostPerformanceSnapshot restore(UUID id,UUID postId,UUID kocId,UUID campaignId,Integer views,
            Integer likes,Integer comments,Integer shares,BigDecimal engagement,Boolean passed,SnapshotType type,
            BigDecimal likeRate,BigDecimal commentRate,BigDecimal shareRate,AnomalyStatus anomaly,String reasons,Instant checkedAt){
        return new PostPerformanceSnapshot(id,postId,kocId,campaignId,views,likes,comments,shares,engagement,passed,
                type,likeRate,commentRate,shareRate,anomaly,reasons,checkedAt);
    }

    public static BigDecimal rateOf(Integer views,Integer value){
        if(views==null||views==0||value==null)return null;
        return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(views),6,RoundingMode.HALF_UP);
    }

    /**
     * (like + comment + share) / view * 100 — 2 chữ số.
     * view null/0 → null (không chia được), stats thiếu → null.
     */
    public static BigDecimal engagementRateOf(Integer viewCount, Integer likeCount,
                                              Integer commentCount, Integer shareCount) {
        if (viewCount == null || viewCount == 0 || likeCount == null
                || commentCount == null || shareCount == null) {
            return null;
        }
        return BigDecimal.valueOf((long) likeCount + commentCount + shareCount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(viewCount), 2, RoundingMode.HALF_UP);
    }

    public UUID getId() { return id; }
    public UUID getPostId() { return postId; }
    public UUID getKocId() { return kocId; }
    public UUID getCampaignId() { return campaignId; }
    public Integer getViewCount() { return viewCount; }
    public Integer getLikeCount() { return likeCount; }
    public Integer getCommentCount() { return commentCount; }
    public Integer getShareCount() { return shareCount; }
    public BigDecimal getEngagementRate() { return engagementRate; }
    public Boolean isPassed() { return passed; }
    public SnapshotType getSnapshotType(){return snapshotType;}
    public BigDecimal getLikeRate(){return likeRate;}
    public BigDecimal getCommentRate(){return commentRate;}
    public BigDecimal getShareRate(){return shareRate;}
    public AnomalyStatus getAnomalyStatus(){return anomalyStatus;}
    public String getAnomalyReasons(){return anomalyReasons;}
    public Instant getCheckedAt() { return checkedAt; }
}
