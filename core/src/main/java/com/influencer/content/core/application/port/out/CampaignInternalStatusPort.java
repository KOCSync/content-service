package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Trạng thái campaign cho job chạy nền (không có JWT người dùng): campaign-service
 * {@code GET /api/v1/internal/campaigns/{id}/status} + X-Internal-Secret.
 *
 * <p>Trả tên enum CampaignStatus (DRAFT, READY_TO_RECRUIT, ACTIVE, COMPLETED, CANCELLED);
 * mọi lỗi (chưa cấu hình secret, lỗi mạng, timeout, mọi 4xx/5xx kể cả 404 — có thể campaign-service chưa có
 * route này hoặc sai base-url) hoặc phản hồi thiếu status → {@code VerificationTemporarilyUnavailableException}:
 * bên gọi giữ việc để thử lại. Job chỉ tạo được cho campaign đang mở nên không có ca "campaign bị xoá".</p>
 */
public interface CampaignInternalStatusPort {
    String requireStatus(UUID campaignId);

    /**
     * Như {@link #requireStatus}, nhưng campaign-service trả lời rõ "không có campaign này" → {@code Optional.empty()}
     * (dùng cho webhook: campaign_id do bên ngoài gửi có thể sai). Lỗi khác vẫn là 503 tạm thời.
     */
    default java.util.Optional<String> findStatus(UUID campaignId) {
        String status = requireStatus(campaignId);
        // null / rỗng không phải "không tồn tại": để bên gọi coi là chưa đọc được (503).
        return java.util.Optional.of(status == null ? "" : status);
    }
}
