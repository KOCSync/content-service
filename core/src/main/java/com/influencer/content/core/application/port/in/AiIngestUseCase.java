package com.influencer.content.core.application.port.in;

/** Job đêm: đẩy snapshot bài đăng + đơn theo mã sang hệ thống AI chấm điểm KOC. */
public interface AiIngestUseCase {

    SyncResult syncAll();

    /** {@code skipped} = chưa cấu hình AI. */
    record SyncResult(boolean skipped, int posts, int kocOrderTotals) {
        public static SyncResult skippedResult() {
            return new SyncResult(true, 0, 0);
        }
    }
}
