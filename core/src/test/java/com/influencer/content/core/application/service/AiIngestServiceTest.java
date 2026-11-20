package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.AiIngestUseCase.SyncResult;
import com.influencer.content.core.application.port.out.AiIngestSourcePort;
import com.influencer.content.core.application.port.out.AiScoringPort;
import com.influencer.content.core.application.port.out.AiScoringPort.AiKocOrderTotals;
import com.influencer.content.core.application.port.out.AiScoringPort.AiPostRecord;
import com.influencer.content.core.application.port.out.AiSyncCursorPort;
import com.influencer.content.core.application.port.out.AiSyncCursorPort.Cursor;
import com.influencer.content.core.domain.model.PlatformType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiIngestServiceTest {

    private static final Instant T0 = Instant.parse("2026-11-20T02:00:00Z");
    private final Clock clock = Clock.fixed(T0.plusSeconds(7200), ZoneOffset.UTC);

    @Test
    void notConfiguredSkipsWithoutReading() {
        FakeSource source = new FakeSource(5);
        SyncResult r = new AiIngestService(source, AiScoringPort.NOT_CONFIGURED, new FakeCursors(), clock, 2).syncAll();
        assertThat(r.skipped()).isTrue();
        assertThat(source.queries).isZero();
    }

    @Test
    void sendsAllPagesThenOrdersAndAdvancesCursor() {
        FakeSource source = new FakeSource(5);
        FakeAi ai = new FakeAi();
        FakeCursors cursors = new FakeCursors();

        SyncResult r = new AiIngestService(source, ai, cursors, clock, 2).syncAll();

        assertThat(r).isEqualTo(new SyncResult(false, 5, 3));
        assertThat(ai.postBatches).extracting(List::size).containsExactly(2, 2, 1);
        assertThat(ai.orderBatches).extracting(List::size).containsExactly(2, 1);
        AiPostRecord last = source.rows.get(4);
        assertThat(cursors.find(AiIngestService.POSTS_CURSOR))
                .contains(new Cursor(last.checkedAt(), last.snapshotId()));

        // Lần chạy sau: không còn snapshot mới
        FakeAi again = new FakeAi();
        new AiIngestService(source, again, cursors, clock, 2).syncAll();
        assertThat(again.postBatches).isEmpty();
    }

    @Test
    void failureKeepsCursorOfLastSuccessfulPage() {
        FakeSource source = new FakeSource(5);
        FakeAi ai = new FakeAi();
        ai.failOnPostBatch = 2;
        FakeCursors cursors = new FakeCursors();

        assertThatThrownBy(() -> new AiIngestService(source, ai, cursors, clock, 2).syncAll())
                .isInstanceOf(AiScoringPort.AiScoringUnavailableException.class);
        AiPostRecord secondRow = source.rows.get(1);
        assertThat(cursors.find(AiIngestService.POSTS_CURSOR))
                .contains(new Cursor(secondRow.checkedAt(), secondRow.snapshotId()));

        // Gửi lại từ lô hỏng
        FakeAi retry = new FakeAi();
        new AiIngestService(source, retry, cursors, clock, 2).syncAll();
        assertThat(retry.postBatches).extracting(List::size).containsExactly(2, 1);
        assertThat(retry.postBatches.get(0).get(0)).isEqualTo(source.rows.get(2));
    }

    @Test
    void sameCheckedAtIsPagedByIdWithoutLoss() {
        FakeSource source = new FakeSource(0);
        for (int i = 0; i < 3; i++) {
            source.rows.add(row(new UUID(0, i + 1), T0));
        }
        FakeAi ai = new FakeAi();
        new AiIngestService(source, ai, new FakeCursors(), clock, 1).syncAll();
        assertThat(ai.postBatches).hasSize(3);
    }

    @Test
    void rejectsBadBatchSize() {
        assertThatThrownBy(() -> new AiIngestService(new FakeSource(0), new FakeAi(), new FakeCursors(), clock, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // -----------------------------------------------------------------------------------------

    private static AiPostRecord row(UUID snapshotId, Instant checkedAt) {
        return new AiPostRecord(snapshotId, UUID.randomUUID(), UUID.randomUUID(), PlatformType.TIKTOK,
                checkedAt.minusSeconds(86_400), checkedAt, 1000, 50, 5, 2, "Review kem chống nắng", null,
                List.of("#skincare"));
    }

    private static final class FakeSource implements AiIngestSourcePort {
        final List<AiPostRecord> rows = new ArrayList<>();
        int queries;

        FakeSource(int n) {
            for (int i = 0; i < n; i++) {
                rows.add(row(new UUID(0, i + 1), T0.plusSeconds(i)));
            }
        }

        @Override
        public List<AiPostRecord> findDailySnapshotsAfter(Instant cursorAt, UUID cursorId, int limit) {
            queries++;
            return rows.stream()
                    .filter(r -> r.checkedAt().isAfter(cursorAt)
                            || (r.checkedAt().equals(cursorAt) && r.snapshotId().compareTo(cursorId) > 0))
                    .sorted(Comparator.comparing(AiPostRecord::checkedAt).thenComparing(AiPostRecord::snapshotId))
                    .limit(limit)
                    .toList();
        }

        @Override
        public List<AiKocOrderTotals> orderTotalsByKoc() {
            return List.of(
                    new AiKocOrderTotals(UUID.randomUUID(), 3, new BigDecimal("450000")),
                    new AiKocOrderTotals(UUID.randomUUID(), 1, new BigDecimal("99000")),
                    new AiKocOrderTotals(UUID.randomUUID(), 0, BigDecimal.ZERO));
        }
    }

    private static final class FakeAi implements AiScoringPort {
        final List<List<AiPostRecord>> postBatches = new ArrayList<>();
        final List<List<AiKocOrderTotals>> orderBatches = new ArrayList<>();
        int failOnPostBatch = -1;
        int postCalls;

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public void ingestPosts(List<AiPostRecord> posts) {
            postCalls++;
            if (postCalls == failOnPostBatch) {
                throw new AiScoringUnavailableException("down", null);
            }
            postBatches.add(List.copyOf(posts));
        }

        @Override
        public void ingestOrders(List<AiKocOrderTotals> totals) {
            orderBatches.add(List.copyOf(totals));
        }
    }

    private static final class FakeCursors implements AiSyncCursorPort {
        private final Map<String, Cursor> map = new HashMap<>();

        @Override
        public Optional<Cursor> find(String name) {
            return Optional.ofNullable(map.get(name));
        }

        @Override
        public void save(String name, Cursor cursor, Instant now) {
            map.put(name, cursor);
        }
    }
}
