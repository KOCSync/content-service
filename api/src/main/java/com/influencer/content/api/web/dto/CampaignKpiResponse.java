package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.CampaignKpiSnapshot;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** KPI campaign — trả cho Business với capturedAt rõ ràng. */
public record CampaignKpiResponse(
        UUID campaignId,
        String capturedAt,
        String capturedAtLabel,
        String nextRefreshAt,
        int totalPosts,
        int verifiedPosts,
        int invalidPosts,
        long totalClicks,
        long totalViews,
        BigDecimal avgEngagementRate,
        BigDecimal clickThroughRate,
        BigDecimal totalAttributedRevenue,
        BigDecimal totalCost,
        BigDecimal roi,
        List<KocEntry> breakdown) {

    public static CampaignKpiResponse from(CampaignKpiSnapshot s, String nextRefreshAt) {
        String captured = s.getCapturedAt().atZone(ZoneOffset.ofHours(7)).format(
                DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String label = s.getCapturedAt().atZone(ZoneOffset.ofHours(7)).format(
                DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        return new CampaignKpiResponse(
                s.getCampaignId(), captured, label, nextRefreshAt,
                s.getTotalPosts(), s.getVerifiedPosts(), s.getInvalidPosts(),
                s.getTotalClicks(), s.getTotalViews(),
                s.getAvgEngagementRate(), s.getClickThroughRate(),
                s.getTotalAttributedRevenue(), s.getTotalCost(), s.getRoi(),
                s.getBreakdown().stream()
                        .map(b -> new KocEntry(b.kocId(), b.handle(), b.posts(), b.clicks(),
                                b.engagementRate(), b.revenue(), b.cost()))
                        .toList());
    }

    public record KocEntry(UUID kocId, String handle, int posts, long clicks,
                           BigDecimal engagementRate,
                           BigDecimal revenue, BigDecimal cost) {
    }
}