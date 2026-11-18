package com.influencer.content.core.application.port.out;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Chống gian lận — sau final-verify báo koc-service cập nhật
 * {@code reputation_score} của KOC (pass → cộng điểm theo engagement,
 * fail → trừ). Implement ở infra gọi internal API koc-service,
 * lỗi chỉ log — KHÔNG chặn final-verify.
 */
public interface KocReputationPort {

    void updateReputation(UUID kocId, BigDecimal engagementRate, boolean passed);
}
