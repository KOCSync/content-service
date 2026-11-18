package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.CampaignKpiSnapshot;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Lưu/truy vấn KPI snapshot của 1 campaign. */
public interface KpiRepositoryPort {

    void save(CampaignKpiSnapshot snapshot);

    /** Snapshot mới nhất của campaign — empty nếu chưa có lần capture nào. */
    Optional<CampaignKpiSnapshot> findLatestByCampaignId(UUID campaignId, UUID businessId);

    /** Thời điểm refresh gần nhất cho mục đích rate limit. */
    Optional<Instant> findLastRefreshTime(UUID campaignId, UUID businessId);
}