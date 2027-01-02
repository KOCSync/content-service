package com.influencer.content.core.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Luật lưu trữ video bản nháp (GDPR, video chứa hình ảnh cá nhân KOC): xoá tệp trên upload-service
 * (Cloudinary destroy) khi đã qua hạn {@code video_delete_after} và không còn lý do giữ.
 */
public interface CleanupDraftVideosUseCase {

    /**
     * Xử lý một lô bản nháp đến hạn (keyset theo id, sau {@code lastId}). {@code enforce = false}: chỉ đếm / log
     * (dry-run). {@code campaignCache}: kết quả kiểm theo campaign dùng lại trong cùng một lượt chạy.
     */
    CleanupBatchResult cleanupNextBatch(Instant now, UUID lastId, int limit, boolean enforce,
                                        Map<UUID, Optional<SkipReason>> campaignCache);

    /** Lý do giữ file (không xoá) ở lượt này; lượt sau kiểm lại. */
    enum SkipReason {
        /** Legal hold còn hiệu lực. */
        LEGAL_HOLD,
        /** Campaign chưa kết thúc (DRAFT / READY_TO_RECRUIT / ACTIVE). */
        CAMPAIGN_RUNNING,
        /** campaign-service không trả được trạng thái / không thấy campaign. */
        CAMPAIGN_STATUS_UNAVAILABLE,
        /** Campaign còn khiếu nại OPEN / IN_REVIEW. */
        DISPUTE_OPEN,
        /** moderation-service chưa cấu hình / lỗi. */
        DISPUTE_STATUS_UNAVAILABLE,
        /** KOC còn bài đăng của campaign chưa qua xác minh cuối. */
        FINAL_VERIFY_PENDING,
        /** Đọc lại thấy chưa tới hạn (luồng khác vừa dời hạn). */
        NOT_DUE,
        /** Tệp dùng chung với bản nháp khác còn phải giữ (chưa tới hạn / legal hold / điều kiện khác). */
        SHARED_FILE_RETAINED,
        /** Không tìm ra tệp trên upload-service để xoá (hoặc bản nháp đã xoá / không còn). */
        NO_FILE,
        /** upload-service lỗi khi xoá — lượt sau thử lại. */
        DELETE_FAILED
    }

    record CleanupBatchResult(int scanned, int removed, int wouldRemove, int failed, UUID lastId,
                              Map<SkipReason, Integer> skipped, List<CleanupFailure> failures) {
    }

    record CleanupFailure(UUID draftId, String reason) {
    }
}
