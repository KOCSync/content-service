package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.UUID;

/**
 * Báo số liệu KPI của nhiệm vụ sang campaign-service:
 * {@code PUT /api/v1/internal/tasks/{taskId}/kpi-result}.
 */
public interface CampaignTaskKpiPort {

    enum Outcome {
        /** 204 — đã ghi, hoặc nhiệm vụ không đặt KPI. */
        RECORDED,
        /** 409 — campaign đã chốt điểm; coi như xong, không thử lại. */
        SCORES_FINALIZED
    }

    /** false khi chưa cấu hình secret nội bộ — job bỏ qua, không gọi. */
    boolean isConfigured();

    /**
     * @throws RuntimeException mọi lỗi khác (404, 5xx, mạng...) — job thử lại lần sau
     */
    Outcome reportKpiResult(UUID taskId, long views, long likes, Instant measuredAt);
}
