package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.AiIngestUseCase;
import com.influencer.content.core.application.port.out.AiIngestSourcePort;
import com.influencer.content.core.application.port.out.AiScoringPort;
import com.influencer.content.core.application.port.out.AiScoringPort.AiKocOrderTotals;
import com.influencer.content.core.application.port.out.AiScoringPort.AiPostRecord;
import com.influencer.content.core.application.port.out.AiSyncCursorPort;
import com.influencer.content.core.application.port.out.AiSyncCursorPort.Cursor;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/**
 * Đẩy dữ liệu sang AI theo lô.
 * <ul>
 *   <li>Bài: daily snapshot mới hơn cursor, mỗi lô gửi xong mới lưu cursor → lỗi giữa chừng thì lần sau gửi tiếp
 *       từ lô hỏng (bên AI ghi đè theo snapshotId nên gửi trùng không sao).</li>
 *   <li>Đơn theo mã: gửi lại toàn bộ tổng theo KOC mỗi lần (ít dòng, luôn đúng số mới nhất).</li>
 * </ul>
 * Lỗi từ AI ném ra ngoài để scheduler log; cursor đã lưu của các lô trước vẫn giữ.
 */
public class AiIngestService implements AiIngestUseCase {

    public static final String POSTS_CURSOR = "ai-ingest-posts";

    private final AiIngestSourcePort source;
    private final AiScoringPort ai;
    private final AiSyncCursorPort cursors;
    private final Clock clock;
    private final int batchSize;

    public AiIngestService(AiIngestSourcePort source, AiScoringPort ai, AiSyncCursorPort cursors,
                           Clock clock, int batchSize) {
        this.source = Objects.requireNonNull(source, "source");
        this.ai = Objects.requireNonNull(ai, "ai");
        this.cursors = Objects.requireNonNull(cursors, "cursors");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("batchSize phải trong 1..1000");
        }
        this.batchSize = batchSize;
    }

    @Override
    public SyncResult syncAll() {
        if (!ai.isConfigured()) {
            return SyncResult.skippedResult();
        }
        int posts = syncPosts();
        int totals = syncOrders();
        return new SyncResult(false, posts, totals);
    }

    private int syncPosts() {
        Cursor cursor = cursors.find(POSTS_CURSOR).orElse(Cursor.START);
        int sent = 0;
        while (true) {
            List<AiPostRecord> page = source.findDailySnapshotsAfter(cursor.at(), cursor.id(), batchSize);
            if (page.isEmpty()) {
                break;
            }
            ai.ingestPosts(page);
            AiPostRecord last = page.get(page.size() - 1);
            cursor = new Cursor(last.checkedAt(), last.snapshotId());
            cursors.save(POSTS_CURSOR, cursor, clock.instant());
            sent += page.size();
            if (page.size() < batchSize) {
                break;
            }
        }
        return sent;
    }

    private int syncOrders() {
        List<AiKocOrderTotals> totals = source.orderTotalsByKoc();
        for (int from = 0; from < totals.size(); from += batchSize) {
            ai.ingestOrders(totals.subList(from, Math.min(from + batchSize, totals.size())));
        }
        return totals.size();
    }
}
