package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.model.PlatformType;
import java.time.*;
import java.util.UUID;

public final class YouTubeAnalyticsService {
    private final ManagePostUseCase posts;
    private final YouTubeQueuePort jobs;
    private final YouTubeAnalyticsCachePort cache;
    private final YouTubeGatewayPort google;
    private final Clock clock;
    public YouTubeAnalyticsService(ManagePostUseCase posts, YouTubeQueuePort jobs, YouTubeAnalyticsCachePort cache,
                                   YouTubeGatewayPort google, Clock clock) {
        this.posts = posts; this.jobs = jobs; this.cache = cache; this.google = google; this.clock = clock;
    }
    public YouTubeAnalyticsCachePort.Snapshot get(UUID business, UUID user, boolean koc, UUID post, boolean refresh) {
        var p = posts.getById(business, user, koc, post);
        if (p.getPlatform() != PlatformType.YOUTUBE) throw new BadRequestException("Bài đăng không thuộc YouTube");
        if (refresh) refresh(post);
        return cache.read(post, today().minusDays(30));
    }
    private LocalDate today() { return LocalDate.now(clock.withZone(ZoneId.of("America/Los_Angeles"))); }
    private void refresh(UUID post) {
        var job = jobs.findByPost(post);
        if (job.isEmpty() || job.get().videoId() == null || !java.util.Set.of("PUBLISHED", "UPLOADED_PRIVATE").contains(job.get().status())) return;
        if (!cache.claim(post, clock.instant())) return;
        var j = job.get();
        try {
            var rows = google.analytics(j.kocId(), j.accountId(), j.videoId(), today().minusDays(30).toString(), today().minusDays(1).toString());
            // Missing days remain absent. Never erase older available data or fill in fabricated zeros.
            cache.success(post, rows, clock.instant());
        } catch (YouTubeGatewayPort.Failure e) {
            cache.failed(post, e.code(), e.retryAt() == null ? clock.instant().plusSeconds(3600) : e.retryAt().plusSeconds(5));
        } catch (RuntimeException e) { cache.failed(post, "SERVICE_UNAVAILABLE", clock.instant().plusSeconds(3600)); }
    }
    public void tick() { for (UUID post : cache.due(clock.instant(), 1)) refresh(post); }
}
