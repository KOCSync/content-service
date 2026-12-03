package com.influencer.content.infra.youtube;

import com.influencer.content.core.application.port.out.YouTubeAnalyticsCachePort;
import com.influencer.content.core.application.port.out.YouTubeGatewayPort.AnalyticsDay;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Component
public class YouTubeAnalyticsCacheAdapter implements YouTubeAnalyticsCachePort {
    private final JdbcTemplate jdbc;
    public YouTubeAnalyticsCacheAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public Snapshot read(UUID post, LocalDate from) {
        var rows = jdbc.query("SELECT * FROM youtube_video_analytics WHERE post_id=? AND metric_day >= ? ORDER BY metric_day",
                (r,n) -> new AnalyticsDay(r.getDate("metric_day").toString(), r.getLong("views"), r.getDouble("minutes_watched"),
                        r.getDouble("average_view_duration"), r.getLong("shares")), post, from);
        var meta = jdbc.query("SELECT last_success_at,last_error FROM youtube_analytics_sync WHERE post_id=?",
                (r,n) -> new Snapshot(rows, r.getTimestamp(1) == null ? null : r.getTimestamp(1).toInstant(), r.getString(2)), post);
        return meta.isEmpty() ? new Snapshot(rows, null, null) : meta.get(0);
    }
    @Override public boolean claim(UUID post, Instant now) {
        return jdbc.update("""
                INSERT INTO youtube_analytics_sync(post_id,next_refresh_at,lease_until) VALUES (?,?,?)
                ON CONFLICT(post_id) DO UPDATE SET lease_until=EXCLUDED.lease_until
                WHERE youtube_analytics_sync.next_refresh_at <= ? AND
                 (youtube_analytics_sync.lease_until IS NULL OR youtube_analytics_sync.lease_until < ?)
                """, post, Timestamp.from(now), Timestamp.from(now.plusSeconds(180)), Timestamp.from(now), Timestamp.from(now)) == 1;
    }
    @Override @Transactional public void success(UUID post, List<AnalyticsDay> rows, Instant now) {
        for (var d : rows) jdbc.update("""
                INSERT INTO youtube_video_analytics(post_id,metric_day,views,minutes_watched,average_view_duration,shares,fetched_at)
                VALUES (?,?,?,?,?,?,?) ON CONFLICT(post_id,metric_day) DO UPDATE SET
                views=EXCLUDED.views,minutes_watched=EXCLUDED.minutes_watched,average_view_duration=EXCLUDED.average_view_duration,
                shares=EXCLUDED.shares,fetched_at=EXCLUDED.fetched_at WHERE youtube_video_analytics.fetched_at <= EXCLUDED.fetched_at
                """, post, LocalDate.parse(d.day()), d.views(), d.minutesWatched(), d.averageViewDuration(), d.shares(), Timestamp.from(now));
        jdbc.update("UPDATE youtube_analytics_sync SET last_success_at=?,next_refresh_at=?,lease_until=NULL,last_error=NULL WHERE post_id=?",
                Timestamp.from(now), Timestamp.from(now.plusSeconds(3600)), post);
    }
    @Override public void failed(UUID post, String code, Instant next) {
        jdbc.update("UPDATE youtube_analytics_sync SET last_error=?,next_refresh_at=?,lease_until=NULL WHERE post_id=?", code, Timestamp.from(next), post);
    }
    @Override public List<UUID> due(Instant now, int limit) {
        return jdbc.query("""
                SELECT j.post_id FROM youtube_posting_jobs j LEFT JOIN youtube_analytics_sync s ON s.post_id=j.post_id
                WHERE j.status IN ('PUBLISHED','UPLOADED_PRIVATE') AND j.video_id IS NOT NULL
                 AND (s.next_refresh_at IS NULL OR s.next_refresh_at <= ?) AND (s.lease_until IS NULL OR s.lease_until < ?)
                ORDER BY COALESCE(s.next_refresh_at,j.created_at),j.created_at LIMIT ?
                """, (r,n) -> r.getObject(1,UUID.class), Timestamp.from(now), Timestamp.from(now), limit);
    }
}
