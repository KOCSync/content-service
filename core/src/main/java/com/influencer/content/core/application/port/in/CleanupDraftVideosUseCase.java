package com.influencer.content.core.application.port.in;

import java.time.Instant;
import java.util.UUID;

/**
 * Rétention policy cho draft video: xoá video của draft APPROVED cũ hơn cutoff
 * (mặc định 30 ngày sau khi nộp) — scheduler chạy hằng ngày.
 */
public interface CleanupDraftVideosUseCase {

    /**
     * Đặt cutoff (thường = now - retention). Trả về số video đã xoá từ storage + clear DB.
     * Draft mà xoá file lỗi sẽ được bỏ qua, xử lý batch tiếp.
     */
    CleanupBatchResult cleanupNextBatch(Instant now, UUID lastId, int limit, boolean enforce);

    record CleanupBatchResult(int scanned, int removed, int failed, UUID lastId,
                              java.util.List<CleanupFailure> failures) {
    }

    record CleanupFailure(UUID draftId, String reason) {
    }
}
