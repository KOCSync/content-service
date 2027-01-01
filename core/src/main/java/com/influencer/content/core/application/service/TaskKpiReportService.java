package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ReportTaskKpiUseCase;
import com.influencer.content.core.application.port.out.CampaignTaskKpiPort;
import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.TaskKpiPostPort;
import com.influencer.content.core.application.port.out.TaskKpiPostPort.TaskPost;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.service.SocialPostUrlParser;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Đo KPI nhiệm vụ (lượt xem/like) tại mốc "đăng + 7 ngày" và báo campaign-service.
 *
 * <ul>
 *   <li>Nhóm bài VERIFIED theo taskId. Nhiệm vụ đến hạn khi MỌI bài VERIFIED đã qua
 *       {@code publishedAt + 7 ngày} và còn bài chưa báo (port chỉ trả các nhiệm vụ đó).</li>
 *   <li>Giá trị mỗi bài = snapshot mới nhất có {@code publishedAt ≤ checkedAt ≤ publishedAt + 7 ngày + 24h};
 *       không có thì snapshot sớm nhất sau mốc đó. Không có snapshot nào kể từ khi đăng → lấy số liệu mới
 *       từ nền tảng (lưu thành snapshot MANUAL_REFRESH, lần sau dùng lại) và dùng nó.
 *       Vẫn không có → bỏ qua nhiệm vụ lần này, hôm sau thử lại.</li>
 *   <li>views/likes = tổng các bài (null = 0). 204/409 → đánh dấu đã báo; lỗi khác → thử lại lần sau.</li>
 * </ul>
 */
public final class TaskKpiReportService implements ReportTaskKpiUseCase {

    static final Duration MEASURE_AFTER = Duration.ofDays(7);
    static final Duration SNAPSHOT_GRACE = Duration.ofHours(24);

    private static final System.Logger LOG = System.getLogger(TaskKpiReportService.class.getName());

    private final TaskKpiPostPort posts;
    private final PostPerformanceRepositoryPort performance;
    private final Map<PlatformType, PlatformVideoQueryPort> videoQueries;
    private final PlatformApiRateLimiterPort rateLimiter;
    private final CampaignTaskKpiPort campaign;
    private final Clock clock;

    public TaskKpiReportService(TaskKpiPostPort posts, PostPerformanceRepositoryPort performance,
                                Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                                PlatformApiRateLimiterPort rateLimiter, CampaignTaskKpiPort campaign,
                                Clock clock) {
        this.posts = Objects.requireNonNull(posts, "posts");
        this.performance = Objects.requireNonNull(performance, "performance");
        this.videoQueries = Objects.requireNonNull(videoQueries, "videoQueries");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.campaign = Objects.requireNonNull(campaign, "campaign");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public int reportDueTasks() {
        if (!campaign.isConfigured()) {
            LOG.log(System.Logger.Level.WARNING,
                    "Task KPI report skipped: campaign internal secret is not configured");
            return 0;
        }
        Instant now = clock.instant();
        Map<UUID, List<TaskPost>> byTask = new LinkedHashMap<>();
        for (TaskPost post : posts.findVerifiedPostsOfUnreportedTasks()) {
            if (post.taskId() == null) continue;
            byTask.computeIfAbsent(post.taskId(), k -> new ArrayList<>()).add(post);
        }
        int reported = 0;
        for (var entry : byTask.entrySet()) {
            try {
                if (reportTask(entry.getKey(), entry.getValue(), now)) reported++;
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Task KPI report failed for task {0}: {1}",
                        entry.getKey(), e.getClass().getSimpleName());
            }
        }
        return reported;
    }

    private boolean reportTask(UUID taskId, List<TaskPost> taskPosts, Instant now) {
        for (TaskPost post : taskPosts) {
            if (post.publishedAt() == null || post.publishedAt().plus(MEASURE_AFTER).isAfter(now)) {
                return false; // còn bài chưa đủ 7 ngày → chờ
            }
        }
        long views = 0;
        long likes = 0;
        Instant measuredAt = null;
        List<UUID> postIds = new ArrayList<>(taskPosts.size());
        for (TaskPost post : taskPosts) {
            Measurement m = measure(post, now);
            if (m == null) {
                LOG.log(System.Logger.Level.WARNING,
                        "Task KPI report postponed for task {0}: no metrics for post {1}", taskId, post.postId());
                return false;
            }
            views += m.views();
            likes += m.likes();
            if (measuredAt == null || m.at().isAfter(measuredAt)) measuredAt = m.at();
            postIds.add(post.postId());
        }
        CampaignTaskKpiPort.Outcome outcome = campaign.reportKpiResult(taskId, views, likes, measuredAt);
        if (outcome == CampaignTaskKpiPort.Outcome.SCORES_FINALIZED) {
            LOG.log(System.Logger.Level.INFO,
                    "Task KPI for task {0} not recorded: campaign scores already finalized", taskId);
        }
        posts.markReported(postIds, now);
        return true;
    }

    private Measurement measure(TaskPost post, Instant now) {
        Instant cutoff = post.publishedAt().plus(MEASURE_AFTER).plus(SNAPSHOT_GRACE);
        PostPerformanceSnapshot best = null;
        PostPerformanceSnapshot firstAfter = null;
        for (PostPerformanceSnapshot s : performance.findByPostId(post.postId())) {
            Instant at = s.getCheckedAt();
            if (at == null || at.isBefore(post.publishedAt())) continue;
            if (at.isAfter(cutoff)) {
                if (firstAfter == null || at.isBefore(firstAfter.getCheckedAt())) firstAfter = s;
            } else if (best == null || at.isAfter(best.getCheckedAt())) {
                best = s;
            }
        }
        // Không có trong cửa sổ: dùng snapshot sớm nhất sau mốc (gần mốc nhất, gồm cả snapshot live
        // đã lưu ở lần trước) — tránh fetch lại mỗi lần làm số liệu trôi xa mốc đăng + 7 ngày.
        if (best == null) best = firstAfter;
        if (best != null) {
            return new Measurement(orZero(best.getViewCount()), orZero(best.getLikeCount()), best.getCheckedAt());
        }
        return fetchLive(post, now);
    }

    private Measurement fetchLive(TaskPost post, Instant now) {
        PlatformVideoQueryPort verifier = videoQueries.get(post.platform());
        if (verifier == null) return null;
        try {
            String externalId = post.externalPostId() != null ? post.externalPostId()
                    : SocialPostUrlParser.parse(post.platform(), post.postUrl()).externalPostId();
            rateLimiter.acquire(post.platform());
            PlatformVideoQueryPort.VideoInfo info = verifier.fetchVideoInfo(post.kocId(), externalId);
            if (info == null || !info.available() || !info.exists()) return null;
            performance.save(PostPerformanceSnapshot.createManualRefresh(post.postId(), post.kocId(),
                    post.campaignId(), info.viewCount(), info.likeCount(), info.commentCount(),
                    info.shareCount(), now));
            return new Measurement(orZero(info.viewCount()), orZero(info.likeCount()), now);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Task KPI live fetch failed for post {0}: {1}",
                    post.postId(), e.getClass().getSimpleName());
            return null;
        }
    }

    private static long orZero(Integer v) {
        return v == null ? 0L : v.longValue();
    }

    private record Measurement(long views, long likes, Instant at) {
    }
}
