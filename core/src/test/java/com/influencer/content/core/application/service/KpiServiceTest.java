package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignFinancePort;
import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.application.port.out.KpiRepositoryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KpiServiceTest {

    private static final UUID BIZ = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID CAMP = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID POST1 = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID POST2 = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID KOC = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final FakeKpiRepository kpiRepo = new FakeKpiRepository();
    private final FakePostRepo postRepo = new FakePostRepo();
    private final FakeClickRepo clickRepo = new FakeClickRepo();
    private final FakePerfRepo perfRepo = new FakePerfRepo();
    private final FakeFinance finance = new FakeFinance();

    private KpiService service() {
        return new KpiService(kpiRepo, postRepo, clickRepo, perfRepo, finance);
    }

    @Test
    void getKpi_chuaCo_traNull() {
        var kpi = service().getKpi(BIZ, CAMP);
        assertThat(kpi).isNull();
    }

    @Test
    void getKpi_coSnapshot_traSnapshot() {
        CampaignKpiSnapshot saved = CampaignKpiSnapshot.create(CAMP, BIZ, 10, 8, 2,
                100L, 0L, null, null, BigDecimal.ZERO, BigDecimal.ZERO, null, List.of(), NOW);
        kpiRepo.save(saved);

        var result = service().getKpi(BIZ, CAMP);
        assertThat(result).isNotNull();
        assertThat(result.getTotalPosts()).isEqualTo(10);
        assertThat(result.getTotalClicks()).isEqualTo(100);
        assertThat(result.getCampaignId()).isEqualTo(CAMP);
    }

    @Test
    void refreshKpi_businessNull_biChan() {
        assertThatThrownBy(() -> service().refreshKpi(null, CAMP))
                .isInstanceOf(com.influencer.content.core.domain.exception.BadRequestException.class);
    }

    @Test
    void refreshKpi_conTrongRateLimit_biChan429() {
        kpiRepo.lastRefreshReturn = Instant.now();

        assertThatThrownBy(() -> service().refreshKpi(BIZ, CAMP))
                .isInstanceOf(com.influencer.content.core.domain.exception.OperationNotPermittedException.class)
                .hasMessageContaining("1 lần/giờ");
    }

    @Test
    void refreshKpi_tinhToanDung() {
        kpiRepo.lastRefreshReturn = Instant.now().minus(java.time.Duration.ofHours(2));

        PublishedPost verified = givenPost(POST1, PostStatus.VERIFIED, KOC);
        postRepo.posts.addAll(List.of(
                verified,
                givenPost(POST2, PostStatus.INVALID, KOC)
        ));
        // Performance cho post VERIFIED (key = id thật của post, không phải draftId)
        perfRepo.snaps.put(verified.getId(), List.of(
                PostPerformanceSnapshot.create(verified.getId(), KOC, CAMP,
                        1000, 50, 10, 5, true, NOW)
        ));
        clickRepo.campaignClicks = 500L;
        finance.returned = new CampaignFinancePort.FinanceSummary(
                new BigDecimal("100000000"), new BigDecimal("25000000"));

        var result = service().refreshKpi(BIZ, CAMP);

        assertThat(result.getTotalPosts()).isEqualTo(2);
        assertThat(result.getVerifiedPosts()).isEqualTo(1);
        assertThat(result.getInvalidPosts()).isEqualTo(1);
        assertThat(result.getTotalClicks()).isEqualTo(500);
        assertThat(result.getTotalViews()).isEqualTo(1000);
        assertThat(result.getAvgEngagementRate()).isEqualByComparingTo("6.50"); // (50+10+5)/1000*100
        assertThat(result.getTotalCost()).isEqualByComparingTo("25000000");
        assertThat(result.getTotalAttributedRevenue()).isEqualByComparingTo("100000000");
        assertThat(result.getRoi()).isEqualByComparingTo("3.0000"); // (100-25)/25
    }

    @Test
    void refreshKpi_dungSnapshotMoiNhat() {
        kpiRepo.lastRefreshReturn = Instant.now().minus(java.time.Duration.ofHours(2));
        PublishedPost verified = givenPost(POST1, PostStatus.VERIFIED, KOC);
        postRepo.posts.add(verified);
        // Repository trả checkedAt giảm dần: mới nhất đứng đầu.
        perfRepo.snaps.put(verified.getId(), List.of(
                PostPerformanceSnapshot.create(verified.getId(), KOC, CAMP, 5000, 100, 0, 0, true, NOW),
                PostPerformanceSnapshot.create(verified.getId(), KOC, CAMP, 1000, 50, 10, 5, true,
                        NOW.minus(java.time.Duration.ofDays(1)))));
        clickRepo.campaignClicks = 0L;
        finance.returned = new CampaignFinancePort.FinanceSummary(BigDecimal.ZERO, BigDecimal.ZERO);

        assertThat(service().refreshKpi(BIZ, CAMP).getTotalViews()).isEqualTo(5000);
    }

    private static PublishedPost givenPost(UUID id, PostStatus status, UUID kocId) {
        PublishedPost post = PublishedPost.create(id, CAMP, BIZ, kocId,
                com.influencer.content.core.domain.model.PlatformType.TIKTOK, null, NOW);
        if (status == PostStatus.VERIFIED) {
            post.markChecked(PostStatus.VERIFIED);
        } else {
            post.markChecked(PostStatus.INVALID);
        }
        return post;
    }

    // ===== fakes =====

    private static final class FakeKpiRepository implements KpiRepositoryPort {
        CampaignKpiSnapshot saved;
        Instant lastRefreshReturn;

        @Override public void save(CampaignKpiSnapshot snapshot) { saved = snapshot; }
        @Override public Optional<CampaignKpiSnapshot> findLatestByCampaignId(UUID c, UUID b) {
            return Optional.ofNullable(saved);
        }
        @Override public Optional<Instant> findLastRefreshTime(UUID c, UUID b) {
            return Optional.ofNullable(lastRefreshReturn);
        }
    }

    @SuppressWarnings("unused")
    private static final class FakePostRepo implements PostRepositoryPort {
        final List<PublishedPost> posts = new java.util.ArrayList<>();

        @Override public PublishedPost save(PublishedPost post) { posts.add(post); return post; }
        @Override public java.util.Optional<PublishedPost> findById(UUID id) { return posts.stream().filter(p -> p.getId().equals(id)).findFirst(); }
        @Override public java.util.Optional<PublishedPost> findByDraftId(UUID id) { return java.util.Optional.empty(); }
        @Override public List<PublishedPost> findByCampaignId(UUID c) { return posts.stream().filter(p -> p.getCampaignId().equals(c)).toList(); }
        @Override public List<PublishedPost> findByBusinessIdAndCampaignId(UUID b, UUID c) { return posts.stream().filter(p -> b.equals(p.getBusinessId()) && c.equals(p.getCampaignId())).toList(); }
        @Override public List<PublishedPost> findByBusinessId(UUID b) { return posts.stream().filter(p -> b.equals(p.getBusinessId())).toList(); }
        @Override public List<PublishedPost> findByKocId(UUID k) { return posts.stream().filter(p -> k.equals(p.getKocId())).toList(); }
        @Override public List<PublishedPost> findByCampaignIdAndKocId(UUID c, UUID k) { return posts.stream().filter(p -> c.equals(p.getCampaignId()) && k.equals(p.getKocId())).toList(); }
        @Override public boolean existsByPlatformAndPostUrlAndIdNot(com.influencer.content.core.domain.model.PlatformType pt, String url, UUID id) { return false; }
        @Override public List<PublishedPost> findAll() { return posts; }
    }

    private static final class FakeClickRepo implements ClickEventRepositoryPort {
        long campaignClicks;

        @Override public void save(com.influencer.content.core.domain.model.ClickEvent event) {}
        @Override public long countByPostId(UUID postId) { return 0; }
        @Override public long countByCampaignId(UUID c) { return campaignClicks; }
    }

    private static final class FakePerfRepo implements PostPerformanceRepositoryPort {
        final java.util.Map<UUID, List<PostPerformanceSnapshot>> snaps = new java.util.HashMap<>();

        @Override public void save(PostPerformanceSnapshot s) { snaps.computeIfAbsent(s.getPostId(), k -> new java.util.ArrayList<>()).add(s); }
        @Override public List<PostPerformanceSnapshot> findByPostId(UUID id) { return snaps.getOrDefault(id, List.of()); }
    }

    private static final class FakeFinance implements CampaignFinancePort {
        FinanceSummary returned = FinanceSummary.EMPTY;

        @Override public FinanceSummary financeOf(UUID campaignId, UUID businessId) { return returned; }
    }
}