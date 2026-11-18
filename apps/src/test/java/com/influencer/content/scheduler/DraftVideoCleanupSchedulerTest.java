package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DraftVideoCleanupSchedulerTest {
    @Test
    void diQuaTatCaTrangKeysetMoiBatchMotTransaction() {
        UUID secondPageCursor = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID finalCursor = UUID.fromString("00000000-0000-0000-0000-000000000003");
        List<UUID> cursors = new ArrayList<>();
        CleanupDraftVideosUseCase useCase = (now, lastId, limit, enforce) -> {
            cursors.add(lastId);
            if (lastId == null) {
                return new CleanupDraftVideosUseCase.CleanupBatchResult(
                        2, 0, 0, secondPageCursor, List.of());
            }
            return new CleanupDraftVideosUseCase.CleanupBatchResult(
                    1, 0, 0, finalCursor, List.of());
        };
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        DraftVideoCleanupScheduler scheduler = new DraftVideoCleanupScheduler(useCase,
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                transactionManager, 2, false);

        scheduler.cleanupExpiredVideos();

        assertThat(cursors).containsExactly(null, secondPageCursor);
    }
}
