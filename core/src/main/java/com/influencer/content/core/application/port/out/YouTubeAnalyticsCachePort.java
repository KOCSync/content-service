package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface YouTubeAnalyticsCachePort {
    record Snapshot(List<YouTubeGatewayPort.AnalyticsDay> rows, Instant fetchedAt, String error) { }
    Snapshot read(UUID postId, java.time.LocalDate from);
    boolean claim(UUID postId, Instant now);
    void success(UUID postId, List<YouTubeGatewayPort.AnalyticsDay> rows, Instant now);
    void failed(UUID postId, String code, Instant next);
    List<UUID> due(Instant now, int limit);
}
