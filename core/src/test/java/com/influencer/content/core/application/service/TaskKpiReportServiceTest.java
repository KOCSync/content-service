package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignTaskKpiPort;
import com.influencer.content.core.application.port.out.CampaignTaskKpiPort.Outcome;
import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort.VideoInfo;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.TaskKpiPostPort;
import com.influencer.content.core.application.port.out.TaskKpiPostPort.TaskPost;
import com.influencer.content.core.domain.exception.SocialVerificationUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TaskKpiReportServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-10T02:45:00Z");

    private TaskKpiPostPort posts;
    private PostPerformanceRepositoryPort performance;
    private PlatformVideoQueryPort tiktok;
    private PlatformVideoQueryPort youtube;
    private CampaignTaskKpiPort campaign;
    private List<PlatformType> rateLimited;
    private TaskKpiReportService service;

    @BeforeEach
    void setUp() {
        posts = mock(TaskKpiPostPort.class);
        performance = mock(PostPerformanceRepositoryPort.class);
        tiktok = mock(PlatformVideoQueryPort.class);
        youtube = mock(PlatformVideoQueryPort.class);
        campaign = mock(CampaignTaskKpiPort.class);
        rateLimited = new ArrayList<>();
        when(campaign.isConfigured()).thenReturn(true);
        when(campaign.reportKpiResult(any(), anyLong(), anyLong(), any())).thenReturn(Outcome.RECORDED);
        PlatformApiRateLimiterPort limiter = rateLimited::add;
        service = new TaskKpiReportService(posts, performance,
                Map.of(PlatformType.TIKTOK, tiktok, PlatformType.YOUTUBE, youtube),
                limiter, campaign, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static TaskPost post(UUID taskId, PlatformType platform, Instant publishedAt) {
        return new TaskPost(UUID.randomUUID(), taskId, UUID.randomUUID(), UUID.randomUUID(), platform,
                "ext-" + UUID.randomUUID(), null, publishedAt);
    }

    private static PostPerformanceSnapshot snap(TaskPost p, Integer views, Integer likes, Instant at) {
        return PostPerformanceSnapshot.restore(UUID.randomUUID(), p.postId(), p.kocId(), p.campaignId(),
                views, likes, 0, 0, null, null, at);
    }

    @SuppressWarnings("unchecked")
    private Collection<UUID> markedIds() {
        ArgumentCaptor<Collection<UUID>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(posts).markReported(ids.capture(), eq(NOW));
        return ids.getValue();
    }

    @Test
    void picksNewestSnapshotWithinPublishedPlus7DaysPlus24h() {
        UUID task = UUID.randomUUID();
        Instant published = Instant.parse("2027-01-01T10:00:00Z");
        TaskPost p = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        Instant boundary = published.plus(Duration.ofDays(8)); // đúng mốc +7 ngày +24h → được dùng
        when(performance.findByPostId(p.postId())).thenReturn(List.of(
                snap(p, 9_000, 900, boundary.plusSeconds(1)),           // quá mốc → bỏ
                snap(p, 5_000, 500, boundary),                          // chọn
                snap(p, 3_000, 300, published.plus(Duration.ofDays(3))),
                snap(p, 99, 9, published.minusSeconds(60))));           // trước khi đăng → bỏ

        assertThat(service.reportDueTasks()).isEqualTo(1);

        verify(campaign).reportKpiResult(task, 5_000, 500, boundary);
        assertThat(markedIds()).containsExactly(p.postId());
        verifyNoInteractions(tiktok);
    }

    @Test
    void snapshotOrderFromRepositoryDoesNotMatter() {
        UUID task = UUID.randomUUID();
        Instant published = Instant.parse("2027-01-01T10:00:00Z");
        TaskPost p = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        Instant day7 = published.plus(Duration.ofDays(7));
        when(performance.findByPostId(p.postId())).thenReturn(List.of(
                snap(p, 100, 10, published.plus(Duration.ofDays(1))),
                snap(p, 700, 70, day7),
                snap(p, 300, 30, published.plus(Duration.ofDays(3)))));

        service.reportDueTasks();

        verify(campaign).reportKpiResult(task, 700, 70, day7);
    }

    @Test
    void sumsAllPostsOfTaskAndTreatsNullAsZero() {
        UUID task = UUID.randomUUID();
        TaskPost a = post(task, PlatformType.TIKTOK, Instant.parse("2027-01-01T00:00:00Z"));
        TaskPost b = post(task, PlatformType.YOUTUBE, Instant.parse("2027-01-02T00:00:00Z"));
        TaskPost c = post(task, PlatformType.TIKTOK, Instant.parse("2027-01-02T12:00:00Z"));
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(a, b, c));
        Instant atA = Instant.parse("2027-01-08T02:00:00Z");
        Instant atB = Instant.parse("2027-01-09T02:00:00Z");
        Instant atC = Instant.parse("2027-01-09T02:00:00Z");
        when(performance.findByPostId(a.postId())).thenReturn(List.of(snap(a, 1_000, null, atA)));
        when(performance.findByPostId(b.postId())).thenReturn(List.of(snap(b, 2_000, 150, atB)));
        when(performance.findByPostId(c.postId())).thenReturn(List.of(snap(c, null, 50, atC)));

        assertThat(service.reportDueTasks()).isEqualTo(1);

        // measuredAt = mốc số liệu muộn nhất đã dùng
        verify(campaign).reportKpiResult(task, 3_000, 200, atB);
        assertThat(markedIds()).containsExactlyInAnyOrder(a.postId(), b.postId(), c.postId());
    }

    @Test
    void groupsByTaskAndReportsEachTaskSeparately() {
        UUID t1 = UUID.randomUUID();
        UUID t2 = UUID.randomUUID();
        Instant published = Instant.parse("2027-01-01T00:00:00Z");
        TaskPost a = post(t1, PlatformType.TIKTOK, published);
        TaskPost b = post(t2, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(a, b));
        Instant at = Instant.parse("2027-01-08T02:00:00Z");
        when(performance.findByPostId(a.postId())).thenReturn(List.of(snap(a, 10, 1, at)));
        when(performance.findByPostId(b.postId())).thenReturn(List.of(snap(b, 20, 2, at)));

        assertThat(service.reportDueTasks()).isEqualTo(2);

        verify(campaign).reportKpiResult(t1, 10, 1, at);
        verify(campaign).reportKpiResult(t2, 20, 2, at);
        verify(posts).markReported(List.of(a.postId()), NOW);
        verify(posts).markReported(List.of(b.postId()), NOW);
    }

    @Test
    void waitsWhileAnyVerifiedPostIsYoungerThan7Days() {
        UUID task = UUID.randomUUID();
        TaskPost old = post(task, PlatformType.TIKTOK, NOW.minus(Duration.ofDays(20)));
        TaskPost young = post(task, PlatformType.TIKTOK, NOW.minus(Duration.ofDays(7)).plusSeconds(1));
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(old, young));

        assertThat(service.reportDueTasks()).isZero();

        verifyNoInteractions(performance, tiktok);
        verify(campaign, never()).reportKpiResult(any(), anyLong(), anyLong(), any());
        verify(posts, never()).markReported(any(), any());
    }

    @Test
    void exactly7DaysAfterPublishIsDue() {
        UUID task = UUID.randomUUID();
        Instant published = NOW.minus(Duration.ofDays(7));
        TaskPost p = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        when(performance.findByPostId(p.postId())).thenReturn(List.of(snap(p, 1, 1, NOW.minusSeconds(900))));

        assertThat(service.reportDueTasks()).isEqualTo(1);
    }

    @Test
    void postWithoutPublishedAtIsNeverDue() {
        UUID task = UUID.randomUUID();
        TaskPost p = post(task, PlatformType.TIKTOK, null);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));

        assertThat(service.reportDueTasks()).isZero();
        verify(campaign, never()).reportKpiResult(any(), anyLong(), anyLong(), any());
    }

    @Test
    void noSnapshotInWindowFetchesLiveMetricsSavesSnapshotAndUsesThem() {
        UUID task = UUID.randomUUID();
        Instant published = Instant.parse("2026-12-20T00:00:00Z");
        TaskPost p = post(task, PlatformType.YOUTUBE, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        // chỉ có snapshot trước khi đăng (lần đăng cũ) → coi như không có
        when(performance.findByPostId(p.postId())).thenReturn(List.of(snap(p, 1, 1, published.minusSeconds(60))));
        when(youtube.fetchVideoInfo(p.kocId(), p.externalPostId())).thenReturn(
                new VideoInfo(true, true, "t", "d", List.of(), 12_000, 800, 5, 1));

        assertThat(service.reportDueTasks()).isEqualTo(1);

        assertThat(rateLimited).containsExactly(PlatformType.YOUTUBE);
        ArgumentCaptor<PostPerformanceSnapshot> saved = ArgumentCaptor.forClass(PostPerformanceSnapshot.class);
        verify(performance).save(saved.capture());
        assertThat(saved.getValue().getSnapshotType()).isEqualTo(PostPerformanceSnapshot.SnapshotType.MANUAL_REFRESH);
        assertThat(saved.getValue().getPostId()).isEqualTo(p.postId());
        verify(campaign).reportKpiResult(task, 12_000, 800, NOW);
        assertThat(markedIds()).containsExactly(p.postId());
    }

    @Test
    void noSnapshotInWindowUsesEarliestSnapshotAfterWindowInsteadOfFetchingAgain() {
        UUID task = UUID.randomUUID();
        Instant published = Instant.parse("2026-12-20T00:00:00Z");
        TaskPost p = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        Instant firstAfter = published.plus(Duration.ofDays(8)).plusSeconds(1);
        when(performance.findByPostId(p.postId())).thenReturn(List.of(
                snap(p, 9_999, 999, NOW.minusSeconds(60)),
                snap(p, 4_000, 400, firstAfter)));

        assertThat(service.reportDueTasks()).isEqualTo(1);

        verify(campaign).reportKpiResult(task, 4_000, 400, firstAfter);
        verifyNoInteractions(tiktok);
        verify(performance, never()).save(any());
    }

    @Test
    void liveFetchParsesExternalIdFromUrlWhenMissing() {
        UUID task = UUID.randomUUID();
        TaskPost p = new TaskPost(UUID.randomUUID(), task, UUID.randomUUID(), UUID.randomUUID(),
                PlatformType.TIKTOK, null, "https://www.tiktok.com/@koc/video/7234567890123456789",
                NOW.minus(Duration.ofDays(8)));
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        when(performance.findByPostId(p.postId())).thenReturn(List.of());
        when(tiktok.fetchVideoInfo(p.kocId(), "7234567890123456789")).thenReturn(
                new VideoInfo(true, true, null, null, List.of(), 50, 5, null, null));

        assertThat(service.reportDueTasks()).isEqualTo(1);
        verify(campaign).reportKpiResult(task, 50, 5, NOW);
    }

    @Test
    void skipsWholeTaskWhenOnePostHasNoMetricsAnywhere() {
        UUID task = UUID.randomUUID();
        Instant published = NOW.minus(Duration.ofDays(10));
        TaskPost ok = post(task, PlatformType.TIKTOK, published);
        TaskPost missing = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(ok, missing));
        when(performance.findByPostId(ok.postId())).thenReturn(List.of(snap(ok, 10, 1, published.plusSeconds(60))));
        when(performance.findByPostId(missing.postId())).thenReturn(List.of());
        when(tiktok.fetchVideoInfo(missing.kocId(), missing.externalPostId()))
                .thenThrow(new SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH"));

        assertThat(service.reportDueTasks()).isZero();

        verify(campaign, never()).reportKpiResult(any(), anyLong(), anyLong(), any());
        verify(posts, never()).markReported(any(), any());
    }

    @Test
    void skipsTaskWhenLiveFetchSaysDeletedOrUnavailableOrNoAdapter() {
        Instant published = NOW.minus(Duration.ofDays(10));
        UUID t1 = UUID.randomUUID();
        UUID t2 = UUID.randomUUID();
        UUID t3 = UUID.randomUUID();
        TaskPost deleted = post(t1, PlatformType.TIKTOK, published);
        TaskPost unavailable = post(t2, PlatformType.TIKTOK, published);
        TaskPost noAdapter = post(t3, PlatformType.FACEBOOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(deleted, unavailable, noAdapter));
        when(performance.findByPostId(any())).thenReturn(List.of());
        when(tiktok.fetchVideoInfo(deleted.kocId(), deleted.externalPostId()))
                .thenReturn(new VideoInfo(true, false, null, null, List.of(), null, null, null, null));
        when(tiktok.fetchVideoInfo(unavailable.kocId(), unavailable.externalPostId()))
                .thenReturn(new VideoInfo(false, false, null, null, List.of(), null, null, null, null));

        assertThat(service.reportDueTasks()).isZero();

        verify(performance, never()).save(any());
        verify(campaign, never()).reportKpiResult(any(), anyLong(), anyLong(), any());
    }

    @Test
    void conflictScoresFinalizedStillMarksReported() {
        UUID task = UUID.randomUUID();
        TaskPost p = post(task, PlatformType.TIKTOK, NOW.minus(Duration.ofDays(9)));
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(p));
        when(performance.findByPostId(p.postId())).thenReturn(List.of(snap(p, 1, 1, NOW.minus(Duration.ofDays(2)))));
        when(campaign.reportKpiResult(any(), anyLong(), anyLong(), any())).thenReturn(Outcome.SCORES_FINALIZED);

        assertThat(service.reportDueTasks()).isEqualTo(1);
        assertThat(markedIds()).containsExactly(p.postId());
    }

    @Test
    void campaignErrorDoesNotMarkAndDoesNotStopOtherTasks() {
        UUID failing = UUID.randomUUID();
        UUID fine = UUID.randomUUID();
        Instant published = NOW.minus(Duration.ofDays(9));
        TaskPost a = post(failing, PlatformType.TIKTOK, published);
        TaskPost b = post(fine, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(a, b));
        Instant at = published.plus(Duration.ofDays(7));
        when(performance.findByPostId(a.postId())).thenReturn(List.of(snap(a, 1, 1, at)));
        when(performance.findByPostId(b.postId())).thenReturn(List.of(snap(b, 2, 2, at)));
        when(campaign.reportKpiResult(eq(failing), anyLong(), anyLong(), any()))
                .thenThrow(new IllegalStateException("500 / 404 / timeout"));

        assertThat(service.reportDueTasks()).isEqualTo(1);

        verify(posts, never()).markReported(eq(List.of(a.postId())), any());
        verify(posts).markReported(List.of(b.postId()), NOW);
    }

    @Test
    void notConfiguredSkipsEverything() {
        when(campaign.isConfigured()).thenReturn(false);

        assertThat(service.reportDueTasks()).isZero();

        verifyNoInteractions(posts, performance, tiktok, youtube);
    }

    @Test
    void nothingToReport() {
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of());

        assertThat(service.reportDueTasks()).isZero();
        verify(campaign, never()).reportKpiResult(any(), anyLong(), anyLong(), any());
    }

    @Test
    void largeTotalsDoNotOverflowInt() {
        UUID task = UUID.randomUUID();
        Instant published = NOW.minus(Duration.ofDays(9));
        TaskPost a = post(task, PlatformType.TIKTOK, published);
        TaskPost b = post(task, PlatformType.TIKTOK, published);
        when(posts.findVerifiedPostsOfUnreportedTasks()).thenReturn(List.of(a, b));
        Instant at = published.plus(Duration.ofDays(7));
        when(performance.findByPostId(a.postId())).thenReturn(List.of(snap(a, Integer.MAX_VALUE, 0, at)));
        when(performance.findByPostId(b.postId())).thenReturn(List.of(snap(b, Integer.MAX_VALUE, 0, at)));

        service.reportDueTasks();

        verify(campaign).reportKpiResult(task, 2L * Integer.MAX_VALUE, 0, at);
    }
}
