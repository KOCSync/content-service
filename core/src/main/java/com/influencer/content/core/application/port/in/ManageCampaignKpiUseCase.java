package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.CampaignKpiSnapshot;

import java.util.UUID;

/** KPI tổng hợp campaign — cho doanh nghiệp xem real-time (1 lần/giờ). */
public interface ManageCampaignKpiUseCase {

    /** Snapshot mới nhất của campaign — null nếu chưa có. */
    CampaignKpiSnapshot getKpi(UUID businessId, UUID campaignId);

    /**
     * Làm mới KPI: gọi platform API cho từng post → tính engagement → query click/ROI.
     * Giới hạn 1 lần/giờ/campaign — nếu chưa đủ giờ trả snapshot cũ + header Retry-After.
     *
     * @return KPI snapshot mới (nếu refresh thành công) hoặc null nếu bị rate-limit
     * @throws org.springframework.web.server.ResponseStatusException 429 kèm Retry-After
     */
    CampaignKpiSnapshot refreshKpi(UUID businessId, UUID campaignId);
}