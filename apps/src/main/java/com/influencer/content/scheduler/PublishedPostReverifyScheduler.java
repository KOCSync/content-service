package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.ManagePostUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PublishedPostReverifyScheduler {
    private static final Logger log = LoggerFactory.getLogger(PublishedPostReverifyScheduler.class);
    private final ManagePostUseCase posts;
    private final int batchSize;

    public PublishedPostReverifyScheduler(
            ManagePostUseCase posts,
            @Value("${app.post-verification.batch-size:500}") int batchSize) {
        this.posts = posts;
        this.batchSize = batchSize;
    }

    @Scheduled(cron = "${app.post-verification.cron:0 0 2 * * *}")
    public void reverify() {
        int processed = posts.reverifyPublishedPosts(batchSize);
        log.info("Daily post ownership reverify processed {} post(s)", processed);
        int snapshots = posts.collectDailyPerformance(batchSize);
        log.info("Daily TikTok performance snapshot saved {} post(s)", snapshots);
    }
}
