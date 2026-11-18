package com.influencer.content.core.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Snapshot KPI tổng hợp của 1 campaign tại thời điểm capturedAt.
 * Append-only — mỗi lần cron hoặc refresh là 1 row mới.
 */
public class CampaignKpiSnapshot {

    private final UUID id;
    private final UUID campaignId;
    private final UUID businessId;
    private final int totalPosts;
    private final int verifiedPosts;
    private final int invalidPosts;
    private final long totalClicks;
    private final long totalViews;
    private final BigDecimal avgEngagementRate;
    private final BigDecimal clickThroughRate;
    private final BigDecimal totalAttributedRevenue;
    private final BigDecimal totalCost;
    private final BigDecimal roi;
    private final List<KocBreakdown> breakdown;
    private final Instant capturedAt;

    public CampaignKpiSnapshot(UUID id, UUID campaignId, UUID businessId,
                               int totalPosts, int verifiedPosts, int invalidPosts,
                               long totalClicks, long totalViews,
                               BigDecimal avgEngagementRate, BigDecimal clickThroughRate,
                               BigDecimal totalAttributedRevenue, BigDecimal totalCost,
                               BigDecimal roi, List<KocBreakdown> breakdown,
                               Instant capturedAt) {
        this.id = id;
        this.campaignId = campaignId;
        this.businessId = businessId;
        this.totalPosts = totalPosts;
        this.verifiedPosts = verifiedPosts;
        this.invalidPosts = invalidPosts;
        this.totalClicks = totalClicks;
        this.totalViews = totalViews;
        this.avgEngagementRate = avgEngagementRate;
        this.clickThroughRate = clickThroughRate;
        this.totalAttributedRevenue = totalAttributedRevenue;
        this.totalCost = totalCost;
        this.roi = roi;
        this.breakdown = breakdown;
        this.capturedAt = capturedAt;
    }

    public static CampaignKpiSnapshot create(UUID campaignId, UUID businessId,
                                              int totalPosts, int verifiedPosts, int invalidPosts,
                                              long totalClicks, long totalViews,
                                              BigDecimal avgEngagementRate, BigDecimal clickThroughRate,
                                              BigDecimal totalAttributedRevenue, BigDecimal totalCost,
                                              BigDecimal roi, List<KocBreakdown> breakdown,
                                              Instant now) {
        return new CampaignKpiSnapshot(UUID.randomUUID(), campaignId, businessId,
                totalPosts, verifiedPosts, invalidPosts,
                totalClicks, totalViews, avgEngagementRate, clickThroughRate,
                totalAttributedRevenue, totalCost, roi,
                breakdown == null ? List.of() : List.copyOf(breakdown), now);
    }

    public static CampaignKpiSnapshot restore(UUID id, UUID campaignId, UUID businessId,
                                               int totalPosts, int verifiedPosts, int invalidPosts,
                                               long totalClicks, long totalViews,
                                               BigDecimal avgEngagementRate, BigDecimal clickThroughRate,
                                               BigDecimal totalAttributedRevenue, BigDecimal totalCost,
                                               BigDecimal roi, Instant capturedAt) {
        return new CampaignKpiSnapshot(id, campaignId, businessId,
                totalPosts, verifiedPosts, invalidPosts,
                totalClicks, totalViews, avgEngagementRate, clickThroughRate,
                totalAttributedRevenue, totalCost, roi, List.of(), capturedAt);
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
    public List<KocBreakdown> getBreakdown() { return breakdown; }
    public Instant getCapturedAt() { return capturedAt; }

    public record KocBreakdown(UUID kocId, String handle, int posts, long clicks,
                               BigDecimal engagementRate,
                               BigDecimal revenue, BigDecimal cost) {
    }
}