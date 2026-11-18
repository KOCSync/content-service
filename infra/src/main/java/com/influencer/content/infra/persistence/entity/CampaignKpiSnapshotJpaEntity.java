package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Bảng campaign_kpi_snapshots — append-only mỗi lần cron/refresh. */
@Entity
@Table(name = "campaign_kpi_snapshots")
public class CampaignKpiSnapshotJpaEntity {

    @Id @Column(name = "id", nullable = false) private UUID id;
    @Column(name = "campaign_id", nullable = false) private UUID campaignId;
    @Column(name = "business_id", nullable = false) private UUID businessId;
    @Column(name = "total_posts") private int totalPosts;
    @Column(name = "verified_posts") private int verifiedPosts;
    @Column(name = "invalid_posts") private int invalidPosts;
    @Column(name = "total_clicks") private long totalClicks;
    @Column(name = "total_views") private long totalViews;
    @Column(name = "avg_engagement_rate", precision = 6, scale = 2) private BigDecimal avgEngagementRate;
    @Column(name = "click_through_rate", precision = 8, scale = 4) private BigDecimal clickThroughRate;
    @Column(name = "total_attributed_revenue", precision = 19, scale = 2) private BigDecimal totalAttributedRevenue;
    @Column(name = "total_cost", precision = 19, scale = 2) private BigDecimal totalCost;
    @Column(name = "roi", precision = 10, scale = 4) private BigDecimal roi;
    @Column(name = "captured_at", nullable = false) private LocalDateTime capturedAt;

    protected CampaignKpiSnapshotJpaEntity() {}

    public static CampaignKpiSnapshotJpaEntity from(CampaignKpiSnapshot snapshot) {
        CampaignKpiSnapshotJpaEntity e = new CampaignKpiSnapshotJpaEntity();
        e.id = snapshot.getId();
        e.campaignId = snapshot.getCampaignId();
        e.businessId = snapshot.getBusinessId();
        e.totalPosts = snapshot.getTotalPosts();
        e.verifiedPosts = snapshot.getVerifiedPosts();
        e.invalidPosts = snapshot.getInvalidPosts();
        e.totalClicks = snapshot.getTotalClicks();
        e.totalViews = snapshot.getTotalViews();
        e.avgEngagementRate = snapshot.getAvgEngagementRate();
        e.clickThroughRate = snapshot.getClickThroughRate();
        e.totalAttributedRevenue = snapshot.getTotalAttributedRevenue();
        e.totalCost = snapshot.getTotalCost();
        e.roi = snapshot.getRoi();
        e.capturedAt = LocalDateTime.ofInstant(snapshot.getCapturedAt(), ZoneOffset.UTC);
        return e;
    }

    public CampaignKpiSnapshot toDomain() {
        return CampaignKpiSnapshot.restore(id, campaignId, businessId,
                totalPosts, verifiedPosts, invalidPosts,
                totalClicks, totalViews, avgEngagementRate, clickThroughRate,
                totalAttributedRevenue, totalCost, roi, capturedAt.toInstant(ZoneOffset.UTC));
    }

    public UUID getId() { return id; }
    public UUID getCampaignId() { return campaignId; }
    public UUID getBusinessId() { return businessId; }
    public int getTotalPosts() { return totalPosts; }
    public int getVerifiedPosts() { return verifiedPosts; }
    public int getInvalidPosts() { return invalidPosts; }
    public long getTotalClicks() { return totalClicks; }
    public long getTotalViews() { return totalViews; }
    public BigDecimal getAvgEngagementRate() { return avgEngagementRate; }
    public BigDecimal getClickThroughRate() { return clickThroughRate; }
    public BigDecimal getTotalAttributedRevenue() { return totalAttributedRevenue; }
    public BigDecimal getTotalCost() { return totalCost; }
    public BigDecimal getRoi() { return roi; }
    public LocalDateTime getCapturedAt() { return capturedAt; }
    public boolean hasRevenue() { return totalAttributedRevenue != null && totalAttributedRevenue.compareTo(BigDecimal.ZERO) > 0; }
}