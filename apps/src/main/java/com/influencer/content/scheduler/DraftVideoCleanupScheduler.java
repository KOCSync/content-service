package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Chính sách lưu trữ video draft — GDPR right to erasure:
 * video KOC chứa hình ảnh cá nhân, không giữ vĩnh viễn trên MinIO.
 * Quét deadline retention theo keyset; mặc định dry-run và chỉ xóa khi enforcement được bật.
 */
@Component
public class DraftVideoCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(DraftVideoCleanupScheduler.class);

    private final CleanupDraftVideosUseCase useCase;
    private final Clock clock;
    private final int batchSize;
    private final boolean enforcementEnabled;
    private final TransactionTemplate transactions;

    public DraftVideoCleanupScheduler(CleanupDraftVideosUseCase useCase, Clock clock,
                                      PlatformTransactionManager transactionManager,
                                      @Value("${app.draft-video.batch-size:500}") int batchSize,
                                      @Value("${app.draft-video.enforcement-enabled:false}") boolean enforcementEnabled) {
        this.useCase = useCase;
        this.clock = clock;
        this.batchSize = batchSize;
        this.enforcementEnabled = enforcementEnabled;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "${app.draft-video.cleanup-cron:0 0 3 * * *}")
    public void cleanupExpiredVideos() {
        Instant now = clock.instant();
        UUID lastId = null;
        int scanned = 0;
        int removed = 0;
        int failed = 0;
        while (true) {
            UUID cursor = lastId;
            CleanupDraftVideosUseCase.CleanupBatchResult batch = transactions.execute(status ->
                    useCase.cleanupNextBatch(now, cursor, batchSize, enforcementEnabled));
            if (batch == null || batch.scanned() == 0) break;
            scanned += batch.scanned();
            removed += batch.removed();
            failed += batch.failed();
            batch.failures().forEach(failure -> log.warn(
                    "Video retention delete failed: draft_id={}, reason={}",
                    failure.draftId(), failure.reason()));
            lastId = batch.lastId();
            if (batch.scanned() < batchSize) break;
        }
        log.info("Video retention run: mode={}, scanned={}, removed={}, failed={}",
                enforcementEnabled ? "ENFORCE" : "DRY_RUN", scanned, removed, failed);
    }
}
