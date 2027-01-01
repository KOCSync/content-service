package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.application.port.out.CampaignFinancePort;
import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.application.port.out.KpiRepositoryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * KPI tổng hợp campaign: clicks + engagement + ROI.
 * Refresh giới hạn 1 lần/giờ theo capturedAt mới nhất.
 */
public class KpiService implements ManageCampaignKpiUseCase {

    private static final Duration RATE_LIMIT = Duration.ofHours(1);

    private final KpiRepositoryPort kpiRepo;
    private final PostRepositoryPort postRepo;
    private final ClickEventRepositoryPort clickRepo;
    private final PostPerformanceRepositoryPort perfRepo;
    private final CampaignFinancePort financePort;

    public KpiService(KpiRepositoryPort kpiRepo, PostRepositoryPort postRepo,
                      ClickEventRepositoryPort clickRepo,
                      PostPerformanceRepositoryPort perfRepo,
                      CampaignFinancePort financePort) {
        this.kpiRepo = kpiRepo;
        this.postRepo = postRepo;
        this.clickRepo = clickRepo;
        this.perfRepo = perfRepo;
        this.financePort = financePort;
    }

    @Override
    public CampaignKpiSnapshot getKpi(UUID businessId, UUID campaignId) {
        return kpiRepo.findLatestByCampaignId(campaignId, businessId).orElse(null);
    }

    @Override
    public CampaignKpiSnapshot refreshKpi(UUID businessId, UUID campaignId) {
        if (businessId == null) {
            throw new BadRequestException("businessId bắt buộc (không phải ADMIN)");
        }
        // rate limit
        Instant lastRefresh = kpiRepo.findLastRefreshTime(campaignId, businessId).orElse(null);
        if (lastRefresh != null) {
            Instant nextAllowed = lastRefresh.plus(RATE_LIMIT);
            if (Instant.now().isBefore(nextAllowed)) {
                throw new com.influencer.content.core.domain.exception.OperationNotPermittedException(
                        "Chỉ được refresh 1 lần/giờ — thử lại sau " + nextAllowed);
            }
        }

        List<PublishedPost> posts = postRepo.findByCampaignId(campaignId).stream()
                .filter(p -> businessId == null || businessId.equals(p.getBusinessId()))
                .filter(p -> p.getStatus() == PostStatus.VERIFIED || p.getStatus() == PostStatus.INVALID)
                .toList();
        int total = posts.size();
        int verified = (int) posts.stream().filter(p -> p.getStatus() == PostStatus.VERIFIED).count();
        int invalid = total - verified;
        long totalViews = 0;
        BigDecimal avgRateAccum = BigDecimal.ZERO;
        int rateSamples = 0;
        for (PublishedPost post : posts) {
            if (post.getStatus() != PostStatus.VERIFIED) continue;
            List<PostPerformanceSnapshot> snaps = perfRepo.findByPostId(post.getId());
            if (snaps.isEmpty()) continue;
            PostPerformanceSnapshot latest = snaps.get(0); // findByPostId sắp checkedAt giảm dần: phần tử đầu là mới nhất
            if (latest.getViewCount() != null) {
                totalViews += latest.getViewCount();
            }
            if (latest.getEngagementRate() != null) {
                avgRateAccum = avgRateAccum.add(latest.getEngagementRate());
                rateSamples++;
            }
        }
        BigDecimal avgEngagementRate = rateSamples > 0
                ? avgRateAccum.divide(BigDecimal.valueOf(rateSamples), 2, RoundingMode.HALF_UP)
                : null;

        long totalClicks = clickRepo.countByCampaignId(campaignId);
        BigDecimal clickThroughRate = totalViews > 0
                ? BigDecimal.valueOf(totalClicks * 100.0 / totalViews)
                .setScale(4, RoundingMode.HALF_UP)
                : null;

        CampaignFinancePort.FinanceSummary finance = financePort.financeOf(campaignId, businessId);
        BigDecimal roi = finance.totalCost().compareTo(BigDecimal.ZERO) > 0
                ? finance.totalAttributedRevenue().subtract(finance.totalCost())
                .divide(finance.totalCost(), 4, RoundingMode.HALF_UP)
                : null;

        CampaignKpiSnapshot snapshot = CampaignKpiSnapshot.create(
                campaignId, businessId, total, verified, invalid,
                totalClicks, totalViews, avgEngagementRate, clickThroughRate,
                finance.totalAttributedRevenue(), finance.totalCost(), roi,
                List.of(), Instant.now());

        kpiRepo.save(snapshot);
        return snapshot;
    }
}