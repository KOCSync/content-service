package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.AiIngestUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 04:00 hằng ngày (sau reverify 02:00 và KPI 02:30): đẩy daily snapshot + caption + đơn theo mã sang AI.
 * AI chưa cấu hình → bỏ qua. AI lỗi → log, lần sau gửi tiếp từ cursor đã lưu.
 */
@Component
public class AiIngestScheduler {

    private static final Logger log = LoggerFactory.getLogger(AiIngestScheduler.class);

    private final AiIngestUseCase ingest;

    public AiIngestScheduler(AiIngestUseCase ingest) {
        this.ingest = ingest;
    }

    @Scheduled(cron = "${app.ai.ingest-cron:0 0 4 * * *}")
    public void run() {
        try {
            AiIngestUseCase.SyncResult result = ingest.syncAll();
            if (result.skipped()) {
                log.debug("AI ingest bỏ qua: chưa cấu hình AI_SCORING_URL");
                return;
            }
            log.info("AI ingest xong: {} snapshot bài, {} KOC có đơn theo mã", result.posts(), result.kocOrderTotals());
        } catch (RuntimeException e) {
            log.warn("AI ingest lỗi, sẽ gửi tiếp ở lần chạy sau: {}", e.getMessage());
        }
    }
}
