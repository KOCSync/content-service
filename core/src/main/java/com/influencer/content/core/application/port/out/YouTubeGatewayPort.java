package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface YouTubeGatewayPort {
    record Settings(String title, String description, String privacy, boolean madeForKids, boolean paidPromotion, boolean consent) { }
    record Progress(long offset, String videoId) { }
    record Video(String videoId, String processing, String privacy) { }
    record AnalyticsDay(String day, long views, double minutesWatched, double averageViewDuration, long shares) { }
    void check(UUID koc, UUID account);
    String initiate(UUID koc, UUID account, Settings settings, long size);
    Progress probe(UUID koc, UUID account, String session, long size);
    Progress upload(UUID koc, UUID account, String session, long size, long offset, byte[] bytes);
    Video status(UUID koc, UUID account, String video);
    java.util.List<AnalyticsDay> analytics(UUID koc, UUID account, String video, String start, String end);
    final class Failure extends RuntimeException {
        private final String code; private final Instant retryAt;
        public Failure(String code, Instant retryAt) { super(code); this.code = code; this.retryAt = retryAt; }
        public String code() { return code; } public Instant retryAt() { return retryAt; }
    }
}
