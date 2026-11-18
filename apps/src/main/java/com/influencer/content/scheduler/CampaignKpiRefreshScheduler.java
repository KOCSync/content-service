package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.stream.Collectors;

@Component
public class CampaignKpiRefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(CampaignKpiRefreshScheduler.class);

    private final ManageCampaignKpiUseCase kpiService;
    private final PostRepositoryPort postRepo;

    public CampaignKpiRefreshScheduler(ManageCampaignKpiUseCase kpiService, PostRepositoryPort postRepo) {
        this.kpiService = kpiService;
        this.postRepo = postRepo;
    }

    /**
     * Chạy sau daily reverify — refresh KPI cho tất cả campaign có bài VERIFIED/INVALID.
     * Không giới hạn tần suất ở đây (rate limit 1h chỉ áp dụng cho manual refresh của Business).
     */
    @Scheduled(cron = "${app.kpi.cron:0 30 2 * * *}")
    public void refreshAll() {
        var campaigns = postRepo.findAll().stream()
                .filter(p -> p.getBusinessId() != null)
                .collect(Collectors.groupingBy(
                        p -> new java.util.AbstractMap.SimpleEntry<>(p.getBusinessId(), p.getCampaignId()),
                        Collectors.counting()));
        int count = 0;
        for (var entry : campaigns.keySet()) {
            try {
                kpiService.refreshKpi(entry.getKey(), entry.getValue());
                count++;
            } catch (Exception e) {
                log.warn("KPI refresh failed for campaign {} business {}: {}",
                        entry.getValue(), entry.getKey(), e.getMessage());
            }
        }
        log.info("Daily KPI refresh completed for {} campaign(s)", count);
    }
}