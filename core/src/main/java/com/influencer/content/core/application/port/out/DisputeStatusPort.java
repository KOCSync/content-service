package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Khiếu nại của campaign ở moderation-service: {@code GET /api/v1/internal/disputes/active?campaignId=}
 * + X-Internal-Secret.
 *
 * <p>true = còn khiếu nại OPEN / IN_REVIEW. Chưa cấu hình URL / secret, lỗi mạng, timeout, phản hồi sai →
 * {@code VerificationTemporarilyUnavailableException}: bên gọi coi như chưa biết và giữ file.</p>
 */
public interface DisputeStatusPort {
    boolean hasActiveDispute(UUID campaignId);
}
