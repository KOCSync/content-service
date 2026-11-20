package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PlatformType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Đẩy dữ liệu sang hệ thống AI chấm điểm KOC (VPS riêng, {@code https://ai.ko-sync.io.vn}).
 * Chỉ gửi đi, không đọc gì về. Lỗi mạng / 4xx / 5xx → {@link AiScoringUnavailableException}.
 */
public interface AiScoringPort {

    /** {@code false} khi chưa cấu hình URL → job ingest bỏ qua. */
    boolean isConfigured();

    void ingestPosts(List<AiPostRecord> posts);

    void ingestOrders(List<AiKocOrderTotals> totals);

    /**
     * Một daily snapshot của một bài, kèm caption mới nhất của bài đó (có thể null).
     * {@code snapshotId} để bên AI ghi đè khi nhận trùng.
     */
    record AiPostRecord(UUID snapshotId, UUID postId, UUID kocId, PlatformType platform,
                        Instant publishedAt, Instant checkedAt,
                        Integer views, Integer likes, Integer comments, Integer shares,
                        String title, String description, List<String> hashtags) {
    }

    /** Tổng đơn đã gán cho KOC qua mã giảm giá (attribution_status = ATTRIBUTED), mọi chiến dịch. */
    record AiKocOrderTotals(UUID kocId, long orders, BigDecimal revenue) {
    }

    class AiScoringUnavailableException extends RuntimeException {
        public AiScoringUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    AiScoringPort NOT_CONFIGURED = new AiScoringPort() {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public void ingestPosts(List<AiPostRecord> posts) {
            throw new IllegalStateException("AI scoring chưa cấu hình (AI_SCORING_URL)");
        }

        @Override
        public void ingestOrders(List<AiKocOrderTotals> totals) {
            throw new IllegalStateException("AI scoring chưa cấu hình (AI_SCORING_URL)");
        }
    };
}
