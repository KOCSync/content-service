package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Mapping {@code post_performance_snapshots} — chỉ insert (append-only). */
@Entity
@Table(name = "post_performance_snapshots")
public class PostPerformanceSnapshotJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "post_id", nullable = false)
    private UUID postId;

    @Column(name = "koc_id")
    private UUID kocId;

    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "view_count")
    private Integer viewCount;

    @Column(name = "like_count")
    private Integer likeCount;

    @Column(name = "comment_count")
    private Integer commentCount;

    @Column(name = "share_count")
    private Integer shareCount;

    @Column(name = "engagement_rate", precision = 6, scale = 2)
    private BigDecimal engagementRate;

    @Column(name = "passed") private Boolean passed;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name="snapshot_type",nullable=false) private PostPerformanceSnapshot.SnapshotType snapshotType;
    @Column(name="like_rate",precision=12,scale=6) private BigDecimal likeRate;
    @Column(name="comment_rate",precision=12,scale=6) private BigDecimal commentRate;
    @Column(name="share_rate",precision=12,scale=6) private BigDecimal shareRate;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name="anomaly_status",nullable=false) private PostPerformanceSnapshot.AnomalyStatus anomalyStatus;
    @Column(name="anomaly_reasons",columnDefinition="text") private String anomalyReasons;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    protected PostPerformanceSnapshotJpaEntity() {
    }

    public static PostPerformanceSnapshotJpaEntity from(PostPerformanceSnapshot snapshot) {
        PostPerformanceSnapshotJpaEntity e = new PostPerformanceSnapshotJpaEntity();
        e.id = snapshot.getId();
        e.postId = snapshot.getPostId();
        e.kocId = snapshot.getKocId();
        e.campaignId = snapshot.getCampaignId();
        e.viewCount = snapshot.getViewCount();
        e.likeCount = snapshot.getLikeCount();
        e.commentCount = snapshot.getCommentCount();
        e.shareCount = snapshot.getShareCount();
        e.engagementRate = snapshot.getEngagementRate();
        e.passed = snapshot.isPassed();
        e.snapshotType=snapshot.getSnapshotType();e.likeRate=snapshot.getLikeRate();e.commentRate=snapshot.getCommentRate();
        e.shareRate=snapshot.getShareRate();e.anomalyStatus=snapshot.getAnomalyStatus();e.anomalyReasons=snapshot.getAnomalyReasons();
        e.checkedAt = LocalDateTime.ofInstant(snapshot.getCheckedAt(), ZoneOffset.UTC);
        return e;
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
    public PostPerformanceSnapshot.SnapshotType getSnapshotType(){return snapshotType;}
    public BigDecimal getLikeRate(){return likeRate;} public BigDecimal getCommentRate(){return commentRate;}
    public BigDecimal getShareRate(){return shareRate;} public PostPerformanceSnapshot.AnomalyStatus getAnomalyStatus(){return anomalyStatus;}
    public String getAnomalyReasons(){return anomalyReasons;}
    public LocalDateTime getCheckedAt() { return checkedAt; }
}
