package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PostCommentRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.out.TikTokCommentPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostComment;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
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

/** Bình luận: quyền xem, cache 1 giờ, provider chưa cấu hình/lỗi, ghi đè cache. */
class PostCommentServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID OTHER_BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String POST_URL = "https://www.tiktok.com/@koc/video/444555666";

    private final FakePostRepo posts = new FakePostRepo();
    private final FakeCommentRepo comments = new FakeCommentRepo();
    private final FakeProvider provider = new FakeProvider();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final AdjustableClock clock = new AdjustableClock(NOW);

    private PostCommentService service() {
        return new PostCommentService(posts, comments, provider, kocResolve, clock);
    }

    private PublishedPost givenPost() {
        return givenPost(PlatformType.TIKTOK, POST_URL);
    }

    private PublishedPost givenPost(PlatformType platform, String url) {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                platform, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        if (url != null) {
            post.confirmPublish(url, NOW);
        }
        posts.rows.put(post.getId(), post);
        return post;
    }

    private void givenCache(UUID postId, Instant fetchedAt) {
        comments.rows.put(postId, List.of(new PostComment(UUID.randomUUID(), postId, "c1",
                "hay quá", 5, 0, "fan", null, NOW, fetchedAt)));
    }

    @Test
    void cacheConHan_traCache_khongGoiProvider() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofMinutes(10)));
        provider.configured = true;

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isTrue();
        assertThat(view.stale()).isFalse();
        assertThat(view.comments()).hasSize(1);
        assertThat(provider.calls).isZero();
    }

    @Test
    void cacheHetHan_goiProviderVaGhiDe() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofHours(2)));
        provider.configured = true;
        provider.page = new TikTokCommentPort.CommentPage(List.of(
                new TikTokCommentPort.VideoComment("c9", "mới", 7, 1, "fan2", null, NOW)), false);

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isTrue();
        assertThat(view.stale()).isFalse();
        assertThat(view.fetchedAt()).isEqualTo(NOW);
        assertThat(view.comments()).extracting(PostComment::commentId).containsExactly("c9");
        assertThat(provider.calls).isEqualTo(1);
        assertThat(provider.lastMax).isEqualTo(100);
        assertThat(comments.rows.get(post.getId())).hasSize(1);
    }

    @Test
    void providerLoi_conCacheCu_traStaleThayViNem() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofHours(2)));
        provider.configured = true;
        provider.failure = new VerificationTemporarilyUnavailableException("boom", null);

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isTrue();
        assertThat(view.stale()).isTrue();
        assertThat(view.reason()).isEqualTo(PostCommentService.PROVIDER_UNAVAILABLE);
        assertThat(view.comments()).hasSize(1);
    }

    @Test
    void providerLoi_khongCache_nemLoiTamThoi() {
        PublishedPost post = givenPost();
        provider.configured = true;
        provider.failure = new VerificationTemporarilyUnavailableException("boom", null);

        assertThatThrownBy(() -> service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void providerChuaCauHinh_khongCache_traAvailableFalse() {
        PublishedPost post = givenPost();
        provider.configured = false;

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isFalse();
        assertThat(view.stale()).isFalse();
        assertThat(view.reason()).isEqualTo(PostCommentService.PROVIDER_NOT_CONFIGURED);
        assertThat(view.comments()).isEmpty();
    }

    @Test
    void providerChuaCauHinh_conCacheCu_traStale() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofHours(3)));
        provider.configured = false;

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isTrue();
        assertThat(view.stale()).isTrue();
        assertThat(view.reason()).isEqualTo(PostCommentService.PROVIDER_NOT_CONFIGURED);
    }

    @Test
    void nenTangKhongPhaiTikTok_traPlatformNotSupported() {
        PublishedPost post = givenPost(PlatformType.YOUTUBE, "https://www.youtube.com/watch?v=abc12345678");
        provider.configured = true;

        var view = service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.available()).isFalse();
        assertThat(view.reason()).isEqualTo(PostCommentService.PLATFORM_NOT_SUPPORTED);
        assertThat(provider.calls).isZero();
    }

    @Test
    void kocKhongPhaiChuBai_biChan() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> service().fetch(UUID.randomUUID(), null, true, false, post.getId()))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void kocChuBai_docDuoc() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofMinutes(5)));

        var view = service().fetch(USER_ID, null, true, false, post.getId());

        assertThat(view.comments()).hasSize(1);
    }

    @Test
    void businessKhacTenant_biChan() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> service().fetch(USER_ID, OTHER_BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void moderator_docDuocBaiCuaNguoiKhac() {
        PublishedPost post = givenPost();
        givenCache(post.getId(), NOW.minus(Duration.ofMinutes(5)));

        var view = service().fetch(UUID.randomUUID(), null, false, true, post.getId());

        assertThat(view.comments()).hasSize(1);
    }

    @Test
    void baiChuaCoUrl_baoConflict() {
        PublishedPost post = givenPost(PlatformType.TIKTOK, null);
        provider.configured = true;

        assertThatThrownBy(() -> service().fetch(USER_ID, BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void postKhongTonTai_baoNotFound() {
        assertThatThrownBy(() -> service().fetch(USER_ID, BUSINESS_ID, false, false, UUID.randomUUID()))
                .isInstanceOf(PostNotFoundException.class);
    }

    private static final class FakePostRepo implements PostRepositoryPort {
        final Map<UUID, PublishedPost> rows = new HashMap<>();

        @Override
        public PublishedPost save(PublishedPost post) {
            rows.put(post.getId(), post);
            return post;
        }

        @Override
        public Optional<PublishedPost> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public Optional<PublishedPost> findByDraftId(UUID draftId) {
            return Optional.empty();
        }

        @Override
        public List<PublishedPost> findByCampaignId(UUID campaignId) {
            return List.of();
        }

        @Override
        public List<PublishedPost> findByBusinessId(UUID businessId) {
            return List.of();
        }

        @Override
        public List<PublishedPost> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return List.of();
        }

        @Override
        public List<PublishedPost> findByKocId(UUID kocId) {
            return List.of();
        }

        @Override
        public List<PublishedPost> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return List.of();
        }

        @Override
        public boolean existsByPlatformAndPostUrlAndIdNot(PlatformType platform, String postUrl, UUID id) {
            return false;
        }

        @Override
        public List<PublishedPost> findAll() {
            return List.copyOf(rows.values());
        }
    }

    private static final class FakeCommentRepo implements PostCommentRepositoryPort {
        final Map<UUID, List<PostComment>> rows = new HashMap<>();

        @Override
        public List<PostComment> findByPostId(UUID postId) {
            return rows.getOrDefault(postId, List.of());
        }

        @Override
        public void replaceForPost(UUID postId, List<PostComment> comments) {
            rows.put(postId, new ArrayList<>(comments));
        }
    }

    private static final class FakeProvider implements TikTokCommentPort {
        boolean configured = true;
        int calls;
        int lastMax;
        RuntimeException failure;
        CommentPage page = new CommentPage(List.of(), false);

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public CommentPage listComments(String postUrl, int maxCount) {
            calls++;
            lastMax = maxCount;
            if (failure != null) {
                throw failure;
            }
            return page;
        }
    }

    private static final class FakeKocResolve implements KocResolvePort {
        private final UUID userId;
        private final UUID kocId;

        FakeKocResolve(UUID userId, UUID kocId) {
            this.userId = userId;
            this.kocId = kocId;
        }

        @Override
        public UUID resolveKocId(UUID candidate) {
            return userId.equals(candidate) ? kocId : null;
        }
    }

    private static final class AdjustableClock extends Clock {
        private Instant now;

        AdjustableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
