package com.influencer.content.core.application.port.out;

import com.influencer.content.core.application.port.out.AiScoringPort.AiKocOrderTotals;
import com.influencer.content.core.application.port.out.AiScoringPort.AiPostRecord;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Đọc dữ liệu cần đẩy sang AI. Infra implement bằng truy vấn đọc (không khoá). */
public interface AiIngestSourcePort {

    /**
     * Daily snapshot có (checked_at, id) lớn hơn cursor, sắp theo (checked_at, id), tối đa {@code limit} dòng.
     * Keyset pagination nên không bỏ sót dòng cùng checked_at.
     */
    List<AiPostRecord> findDailySnapshotsAfter(Instant cursorAt, UUID cursorId, int limit);

    List<AiKocOrderTotals> orderTotalsByKoc();
}
