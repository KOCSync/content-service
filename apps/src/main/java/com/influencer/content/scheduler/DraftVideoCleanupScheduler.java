package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase;
import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase.SkipReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Luật lưu trữ video bản nháp (GDPR — video chứa hình ảnh cá nhân KOC): quét hạn xoá theo keyset, xoá tệp qua
 * upload-service. Mặc định dry-run ({@code app.draft-video.enforcement-enabled=false}) chỉ đếm và log.
 * Không có ShedLock: nhiều pod cùng chạy thì upload-service xoá idempotent, đánh dấu {@code video_deleted_at}
 * giữ mốc đầu tiên.
 */
@Component
public class DraftVideoCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(DraftVideoCleanupScheduler.class);

    private final CleanupDraftVideosUseCase useCase;
    private final Clock clock;
    private final int batchSize;
    private final boolean enforcementEnabled;

    public DraftVideoCleanupScheduler(CleanupDraftVideosUseCase useCase, Clock clock,
                                      @Value("${app.draft-video.batch-size:500}") int batchSize,
                                      @Value("${app.draft-video.enforcement-enabled:false}") boolean enforcementEnabled) {
        this.useCase = useCase;
        this.clock = clock;
        this.batchSize = Math.max(1, batchSize);
        this.enforcementEnabled = enforcementEnabled;
    }

    @Scheduled(cron = "${app.draft-video.cleanup-cron:0 0 3 * * *}")
    public void cleanupExpiredVideos() {
        Instant now = clock.instant();
        Map<UUID, Optional<SkipReason>> campaignCache = new HashMap<>();
        Map<SkipReason, Integer> skipped = new EnumMap<>(SkipReason.class);
        UUID lastId = null;
        int scanned = 0;
        int removed = 0;
        int wouldRemove = 0;
        int failed = 0;
        while (true) {
            CleanupDraftVideosUseCase.CleanupBatchResult batch;
            try {
                batch = useCase.cleanupNextBatch(now, lastId, batchSize, enforcementEnabled, campaignCache);
            } catch (RuntimeException e) {
                log.error("Video retention run aborted after scanned={}: {}", scanned, e.getMessage(), e);
                break;
            }
            if (batch == null || batch.scanned() == 0) break;
            scanned += batch.scanned();
            removed += batch.removed();
            wouldRemove += batch.wouldRemove();
            failed += batch.failed();
            batch.skipped().forEach((reason, count) -> skipped.merge(reason, count, Integer::sum));
            batch.failures().forEach(failure -> log.warn(
                    "Video retention delete failed: draft_id={}, reason={}", failure.draftId(), failure.reason()));
            if (batch.lastId() == null || batch.lastId().equals(lastId)) break;
            lastId = batch.lastId();
            if (batch.scanned() < batchSize) break;
        }
        log.info("Video retention run: mode={}, scanned={}, removed={}, wouldRemove={}, failed={}, kept={}",
                enforcementEnabled ? "ENFORCE" : "DRY_RUN", scanned, removed, wouldRemove, failed, skipped);
    }
}
