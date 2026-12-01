package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PostCaptionPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.VideoRetentionReason;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Làm mới số liệu: quyền, cooldown, chưa xác nhận URL, video không tồn tại, lỗi tạm thời, lưu MANUAL_REFRESH. */
class RefreshPostMetricsServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_BUSINESS_ID = UUID.randomUUID();
    private static final String POST_URL = "https://www.tiktok.com/@koc/video/987654321";

    private final FakePostRepo posts = new FakePostRepo();
    private final FakePerformanceRepo performance = new FakePerformanceRepo();
    private final FakeCaptionPort captions = new FakeCaptionPort();
    private final FakeVideos videos = new FakeVideos();
    private final CountingRateLimiter rateLimiter = new CountingRateLimiter();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final AdjustableClock clock = new AdjustableClock(NOW);

    private RefreshPostMetricsService service() {
        return new RefreshPostMetricsService(posts, performance, captions,
                Map.of(PlatformType.TIKTOK, videos), rateLimiter, kocResolve, clock);
    }

    private PublishedPost givenConfirmedPost() {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        post.confirmPublish(POST_URL, NOW);
        posts.rows.put(post.getId(), post);
        return post;
    }

    @Test
    void kocChuBai_luuSnapshotManualRefresh() {
        PublishedPost post = givenConfirmedPost();

        PostPerformanceSnapshot snapshot = service().refresh(USER_ID, null, true, false, post.getId());

        assertThat(snapshot.getSnapshotType()).isEqualTo(PostPerformanceSnapshot.SnapshotType.MANUAL_REFRESH);
        assertThat(snapshot.getViewCount()).isEqualTo(1000);
        assertThat(snapshot.getLikeCount()).isEqualTo(50);
        assertThat(performance.saved).hasSize(1);
        assertThat(rateLimiter.acquired).isEqualTo(1);
        assertThat(captions.upserted).isTrue();
        // Không đổi trạng thái post
        assertThat(posts.rows.get(post.getId()).getStatus()).isEqualTo(PostStatus.VERIFIED);
    }

    @Test
    void kocKhacChuBai_biChan() {
        PublishedPost post = givenConfirmedPost();
        FakeKocResolve other = new FakeKocResolve(USER_ID, UUID.randomUUID());
        var svc = new RefreshPostMetricsService(posts, performance, captions,
                Map.of(PlatformType.TIKTOK, videos), rateLimiter, other, clock);

        assertThatThrownBy(() -> svc.refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void businessKhacTenant_biChan() {
        PublishedPost post = givenConfirmedPost();

        assertThatThrownBy(() -> service().refresh(USER_ID, OTHER_BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void moderator_duocLamMoiBaiCuaNguoiKhac() {
        PublishedPost post = givenConfirmedPost();

        PostPerformanceSnapshot snapshot = service().refresh(USER_ID, null, false, true, post.getId());

        assertThat(snapshot.getSnapshotType()).isEqualTo(PostPerformanceSnapshot.SnapshotType.MANUAL_REFRESH);
        assertThat(performance.saved).hasSize(1);
    }

    @Test
    void postChuaXacNhanUrl_traConflict() {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.rows.put(post.getId(), post);

        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no confirmed URL");
    }

    @Test
    void vuaLamMoi_trongCooldown_traConflict() {
        PublishedPost post = givenConfirmedPost();
        performance.saved.add(PostPerformanceSnapshot.createManualRefresh(post.getId(), KOC_ID, CAMPAIGN_ID,
                10, 1, 0, 0, NOW.minusSeconds(10)));

        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("less than 60 seconds");
    }

    @Test
    void quaCooldown_choLamMoiLai() {
        PublishedPost post = givenConfirmedPost();
        performance.saved.add(PostPerformanceSnapshot.createManualRefresh(post.getId(), KOC_ID, CAMPAIGN_ID,
                10, 1, 0, 0, NOW.minusSeconds(61)));

        PostPerformanceSnapshot snapshot = service().refresh(USER_ID, null, true, false, post.getId());

        assertThat(snapshot.getViewCount()).isEqualTo(1000);
        assertThat(performance.saved).hasSize(2);
    }

    @Test
    void videoKhongTonTai_traConflict() {
        PublishedPost post = givenConfirmedPost();
        videos.exists = false;

        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no longer exists");
        assertThat(performance.saved).isEmpty();
    }

    @Test
    void loiTamThoiCuaPlatform_traSys002() {
        PublishedPost post = givenConfirmedPost();
        videos.failure = new IllegalStateException("boom");

        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void tokenHetHan_traSys002() {
        PublishedPost post = givenConfirmedPost();
        videos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH");

        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void postKhongTonTai_traPostNotFound() {
        assertThatThrownBy(() -> service().refresh(USER_ID, null, true, false, UUID.randomUUID()))
                .isInstanceOf(PostNotFoundException.class);
    }

    // ---------- fakes ----------

    private static final class AdjustableClock extends Clock {
        private Instant now;

        AdjustableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static final class CountingRateLimiter implements PlatformApiRateLimiterPort {
        int acquired;

        @Override public void acquire(PlatformType platform) { acquired++; }
    }

    private static final class FakeKocResolve implements KocResolvePort {
        private final UUID userId;
        private final UUID kocId;

        FakeKocResolve(UUID userId, UUID kocId) {
            this.userId = userId;
            this.kocId = kocId;
        }

        @Override public UUID resolveKocId(UUID caller) {
            return userId.equals(caller) ? kocId : null;
        }
    }

    private static final class FakePostRepo implements PostRepositoryPort {
        final Map<UUID, PublishedPost> rows = new HashMap<>();

        @Override public PublishedPost save(PublishedPost post) {
            rows.put(post.getId(), post);
            return post;
        }

        @Override public Optional<PublishedPost> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override public Optional<PublishedPost> findByDraftId(UUID draftId) {
            return rows.values().stream().filter(p -> p.getDraftId().equals(draftId)).findFirst();
        }

        @Override public List<PublishedPost> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(p -> campaignId.equals(p.getCampaignId())).toList();
        }

        @Override public List<PublishedPost> findByBusinessId(UUID businessId) {
            return List.of();
        }

        @Override public List<PublishedPost> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return List.of();
        }

        @Override public List<PublishedPost> findByKocId(UUID kocId) {
            return List.of();
        }

        @Override public List<PublishedPost> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return List.of();
        }

        @Override public boolean existsByPlatformAndPostUrlAndIdNot(PlatformType platform, String postUrl, UUID id) {
            return false;
        }

        @Override public List<PublishedPost> findAll() {
            return List.copyOf(rows.values());
        }
    }

    private static final class FakePerformanceRepo implements PostPerformanceRepositoryPort {
        final List<PostPerformanceSnapshot> saved = new ArrayList<>();

        @Override public void save(PostPerformanceSnapshot snapshot) {
            saved.add(snapshot);
        }

        @Override public List<PostPerformanceSnapshot> findByPostId(UUID postId) {
            return saved.stream().filter(s -> s.getPostId().equals(postId)).toList();
        }
    }

    private static final class FakeCaptionPort implements PostCaptionPort {
        boolean upserted;

        @Override public void upsert(UUID postId, UUID kocId, String title, String description,
                                     List<String> hashtags, Instant now) {
            upserted = true;
        }

        @Override public Optional<Caption> find(UUID postId) {
            return Optional.empty();
        }
    }

    private static final class FakeVideos implements PlatformVideoQueryPort {
        boolean exists = true;
        RuntimeException failure;

        @Override public PlatformType platform() {
            return PlatformType.TIKTOK;
        }

        @Override public VideoInfo fetchVideoInfo(UUID kocId, String videoId) {
            if (failure != null) {
                throw failure;
            }
            return new VideoInfo(true, exists, "Title", "Desc", List.of("#tag"), 1000, 50, 8, 3);
        }
    }
}
