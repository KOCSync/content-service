package com.influencer.content.core.application.port.out;

import java.util.Optional;
import java.util.UUID;

/**
 * Trạng thái campaign cho job chạy nền (không có JWT người dùng): campaign-service
 * {@code GET /api/v1/internal/campaigns/{id}/status} + X-Internal-Secret.
 *
 * <p>Trả tên enum CampaignStatus (DRAFT, READY_TO_RECRUIT, ACTIVE, COMPLETED, CANCELLED);
 * {@code Optional.empty()} = campaign không tồn tại (404). Chưa cấu hình secret, lỗi mạng, timeout, 4xx/5xx khác
 * hoặc phản hồi thiếu status → {@code VerificationTemporarilyUnavailableException}: bên gọi giữ việc để thử lại.</p>
 */
public interface CampaignInternalStatusPort {
    Optional<String> findStatus(UUID campaignId);
}
