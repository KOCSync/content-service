package com.influencer.content.scheduling;

import com.influencer.content.core.application.service.YouTubePublishingService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.youtube.publishing-enabled", havingValue = "true")
public class YouTubePublishingWorker {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(YouTubePublishingWorker.class);
    private final YouTubePublishingService service;
    public YouTubePublishingWorker(YouTubePublishingService service) { this.service = service; }
    @Scheduled(fixedDelayString = "${app.youtube.worker-delay-ms:5000}")
    public void tick() {
        try { service.runOne(); }
        catch (RuntimeException e) { log.warn("YouTube queue worker failed type={}", e.getClass().getSimpleName()); }
    }
}
