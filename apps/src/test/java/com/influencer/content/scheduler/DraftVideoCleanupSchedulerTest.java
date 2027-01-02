package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase.CleanupBatchResult;
import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase.SkipReason;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DraftVideoCleanupSchedulerTest {

    private static final Instant NOW = Instant.parse("2027-01-03T03:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    /** Ghi lại các lần gọi, trả lần lượt các lô cho sẵn. */
    static final class ScriptedUseCase implements CleanupDraftVideosUseCase {
        final List<Object[]> calls = new ArrayList<>();
        final List<Object> script;
        int next;

        ScriptedUseCase(Object... script) {
            this.script = List.of(script);
        }

        @Override
        public CleanupBatchResult cleanupNextBatch(Instant now, UUID lastId, int limit, boolean enforce,
                                                   Map<UUID, Optional<SkipReason>> cache) {
            calls.add(new Object[]{now, lastId, limit, enforce, cache});
            Object r = next < script.size() ? script.get(next++) : empty();
            if (r instanceof RuntimeException e) throw e;
            return (CleanupBatchResult) r;
        }
    }

    private static CleanupBatchResult empty() {
        return new CleanupBatchResult(0, 0, 0, 0, null, Map.of(), List.of());
    }

    private static CleanupBatchResult full(int size, UUID last) {
        return new CleanupBatchResult(size, size - 1, 0, 1, last, Map.of(SkipReason.CAMPAIGN_RUNNING, 0),
                List.of(new CleanupDraftVideosUseCase.CleanupFailure(UUID.randomUUID(), "503")));
    }

    @Test
    void quetNhieuLoTheoKeyset_dungKhiLoThieu_cungCacheVaMocThoiGian() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        ScriptedUseCase useCase = new ScriptedUseCase(full(2, a), full(2, b),
                new CleanupBatchResult(1, 1, 0, 0, UUID.randomUUID(), Map.of(), List.of()));

        new DraftVideoCleanupScheduler(useCase, clock, 2, true).cleanupExpiredVideos();

        assertThat(useCase.calls).hasSize(3);
        assertThat(useCase.calls.get(0)[1]).isNull();
        assertThat(useCase.calls.get(1)[1]).isEqualTo(a);
        assertThat(useCase.calls.get(2)[1]).isEqualTo(b);
        assertThat(useCase.calls).allSatisfy(c -> {
            assertThat(c[0]).isEqualTo(NOW);
            assertThat(c[2]).isEqualTo(2);
            assertThat(c[3]).isEqualTo(true);
            assertThat(c[4]).isSameAs(useCase.calls.get(0)[4]);
        });
    }

    @Test
    void macDinhDryRun_truyenEnforceFalse() {
        ScriptedUseCase useCase = new ScriptedUseCase(empty());
        new DraftVideoCleanupScheduler(useCase, clock, 500, false).cleanupExpiredVideos();
        assertThat(useCase.calls).hasSize(1);
        assertThat(useCase.calls.get(0)[3]).isEqualTo(false);
    }

    @Test
    void loiGiuaChung_dungLuotKhongNemRaNgoai() {
        ScriptedUseCase useCase = new ScriptedUseCase(full(2, UUID.randomUUID()), new IllegalStateException("db down"));
        new DraftVideoCleanupScheduler(useCase, clock, 2, true).cleanupExpiredVideos();
        assertThat(useCase.calls).hasSize(2);
    }

    @Test
    void lastIdKhongTien_dungDeKhongLapVoHan() {
        UUID same = UUID.randomUUID();
        ScriptedUseCase useCase = new ScriptedUseCase(full(2, same), full(2, same), full(2, same));
        new DraftVideoCleanupScheduler(useCase, clock, 2, true).cleanupExpiredVideos();
        assertThat(useCase.calls).hasSize(2);
    }
}
