package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Trạng thái hiện tại của campaign, đọc từ campaign-service.
 *
 * <p>Trả tên enum CampaignStatus của campaign-service (DRAFT, READY_TO_RECRUIT, ACTIVE, COMPLETED, CANCELLED).
 * Lỗi mạng / timeout / 5xx / phản hồi thiếu status → {@code VerificationTemporarilyUnavailableException} (503).</p>
 */
public interface CampaignStatusPort {
    String requireStatus(UUID campaignId);
}
