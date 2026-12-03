package com.influencer.content.scheduling;

import com.influencer.content.core.application.service.YouTubeAnalyticsService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="app.youtube.publishing-enabled",havingValue="true")
public class YouTubeAnalyticsWorker {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(YouTubeAnalyticsWorker.class);
    private final YouTubeAnalyticsService service;
    public YouTubeAnalyticsWorker(YouTubeAnalyticsService service) { this.service=service; }
    @Scheduled(fixedDelayString="${app.youtube.analytics-delay-ms:60000}")
    public void tick() {
        try { service.tick(); } catch (RuntimeException e) { log.warn("YouTube analytics worker failed type={}",e.getClass().getSimpleName()); }
    }
}
