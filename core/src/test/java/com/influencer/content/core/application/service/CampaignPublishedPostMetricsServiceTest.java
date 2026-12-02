package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.KocIdentityPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishedPostMetrics;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bảng "Bài đã đăng" của Business: kiểm chủ campaign, resolve KOC một lần / kocId,
 * ADMIN (businessId null) không kiểm chủ, và giữ nguyên khi resolve lỗi.
 */
class CampaignPublishedPostMetricsServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID OTHER_BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_A = UUID.randomUUID();
    private static final UUID KOC_B = UUID.randomUUID();

    private final FakePostRepo posts = new FakePostRepo();
    private final FakeOwner owner = new FakeOwner();
    private final FakeKocIdentity identities = new FakeKocIdentity();

    private CampaignPublishedPostMetricsService service() {
        return new CampaignPublishedPostMetricsService(posts, owner, identities);
    }

    @Test
    void businessOwner_seesRowsWithKocIdentity() {
        posts.rows = List.of(
                row(KOC_A, "NORMAL", 12),
                row(KOC_A, "REVIEW", 3),
                row(KOC_B, "NORMAL", 5));
        owner.businessId = BUSINESS_ID;
        identities.put(KOC_A, "KOC001", "Nguyễn A");
        identities.put(KOC_B, "KOC002", "Trần B");

        List<PublishedPostMetrics> result = service().publishedPostMetrics(BUSINESS_ID, CAMPAIGN_ID);

        assertThat(result).hasSize(3);
        assertThat(result.get(0).kocCode()).isEqualTo("KOC001");
        assertThat(result.get(0).kocName()).isEqualTo("Nguyễn A");
        assertThat(result.get(0).snapshotCount()).isEqualTo(12);
        assertThat(result.get(0).latestAnomalyStatus()).isEqualTo("NORMAL");
        assertThat(result.get(2).kocCode()).isEqualTo("KOC002");
        // KOC_A chỉ resolve 1 lần dù có 2 bài (cache trong bộ nhớ service).
        assertThat(identities.callsFor(KOC_A)).isEqualTo(1);
    }

    @Test
    void businessNotOwner_isRejected() {
        posts.rows = List.of(row(KOC_A, "NORMAL", 1));
        owner.businessId = BUSINESS_ID;

        assertThatThrownBy(() -> service().publishedPostMetrics(OTHER_BUSINESS_ID, CAMPAIGN_ID))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void adminNullBusiness_skipsOwnershipCheck() {
        posts.rows = List.of(row(KOC_A, "NORMAL", 1));
        identities.put(KOC_A, "KOC001", "Nguyễn A");

        List<PublishedPostMetrics> result = service().publishedPostMetrics(null, CAMPAIGN_ID);

        assertThat(result).hasSize(1);
        assertThat(owner.calledRuntimeException).isFalse();
        assertThat(result.get(0).kocCode()).isEqualTo("KOC001");
    }

    @Test
    void kocResolveFails_keepsRowWithNullIdentity() {
        posts.rows = List.of(row(KOC_A, "NORMAL", 1));
        owner.businessId = BUSINESS_ID;
        identities.fail = true;

        List<PublishedPostMetrics> result = service().publishedPostMetrics(BUSINESS_ID, CAMPAIGN_ID);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).kocCode()).isNull();
        assertThat(result.get(0).kocName()).isNull();
    }

    private PublishedPostMetrics row(UUID kocId, String anomaly, long count) {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, kocId,
                PlatformType.TIKTOK, null, NOW);
        return new PublishedPostMetrics(post, count, anomaly, null, null);
    }

    static class FakePostRepo implements PostRepositoryPort {
        List<PublishedPostMetrics> rows = List.of();

        @Override
        public PublishedPost save(PublishedPost post) { return post; }
        @Override
        public java.util.Optional<PublishedPost> findById(UUID id) { return java.util.Optional.empty(); }
        @Override
        public java.util.Optional<PublishedPost> findByDraftId(UUID draftId) { return java.util.Optional.empty(); }
        @Override
        public List<PublishedPost> findByCampaignId(UUID campaignId) { return List.of(); }
        @Override
        public List<PublishedPost> findByBusinessId(UUID businessId) { return List.of(); }
        @Override
        public List<PublishedPost> findByBusinessIdAndCampaignId(UUID b, UUID c) { return List.of(); }
        @Override
        public List<PublishedPost> findByKocId(UUID kocId) { return List.of(); }
        @Override
        public List<PublishedPost> findByCampaignIdAndKocId(UUID c, UUID k) { return List.of(); }
        @Override
        public boolean existsByPlatformAndPostUrlAndIdNot(PlatformType p, String url, UUID id) { return false; }
        @Override
        public List<PublishedPost> findAll() { return List.of(); }
        @Override
        public List<PublishedPostMetrics> findByCampaignIdWithMetrics(UUID campaignId) { return rows; }
    }

    static class FakeOwner implements CampaignOwnerPort {
        UUID businessId;
        boolean calledRuntimeException = false;

        @Override
        public UUID requireBusinessId(UUID campaignId) {
            return businessId;
        }
    }

    static class FakeKocIdentity implements KocIdentityPort {
        private final java.util.Map<UUID, KocIdentity> map = new java.util.HashMap<>();
        private final java.util.Map<UUID, Integer> calls = new java.util.HashMap<>();
        boolean fail = false;

        void put(UUID kocId, String code, String name) {
            map.put(kocId, new KocIdentity(code, name));
        }

        int callsFor(UUID kocId) {
            return calls.getOrDefault(kocId, 0);
        }

        @Override
        public KocIdentity resolve(UUID kocId) {
            calls.merge(kocId, 1, Integer::sum);
            return fail ? null : map.get(kocId);
        }
    }
}
