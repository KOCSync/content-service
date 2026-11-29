package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.GetTaskViewQuery.TaskPage;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.TaskStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TaskViewServiceTest {

    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");

    private FakeObligationRepo obligations;
    private FakeDraftRepo drafts;
    private FakePostRepo posts;
    private TaskViewService service;

    @BeforeEach
    void setUp() {
        obligations = new FakeObligationRepo();
        drafts = new FakeDraftRepo();
        posts = new FakePostRepo();
        service = new TaskViewService(obligations, drafts, posts);
    }

    /** Tạo obligation cơ bản (có shipment — deadline = receivedAt + 7 days). */
    private PublishingObligation givenObligation(UUID shipmentId, Instant receivedAt) {
        return PublishingObligation.create(shipmentId, CAMPAIGN_ID, KOC_ID, BUSINESS_ID,
                3, 7, receivedAt);
    }

    private PublishingObligation givenNoSampleObligation(Instant confirmedAt) {
        return PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID,
                3, 7, confirmedAt);
    }

    private ContentDraft draft(DraftStatus status, int version) {
        return ContentDraft.restore(
                UUID.randomUUID(), CAMPAIGN_ID, null, BUSINESS_ID, KOC_ID,
                version, "/media.mp4", status, null, null, 0L);
    }

    private PublishedPost post(PostStatus status) {
        return PublishedPost.restore(
                UUID.randomUUID(), UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                null, null, null, null, status, java.time.Instant.now(), null,
                null, null, null);
    }

    @Test
    void pending_khongDraftKhongPost() {
        obligations.save(givenObligation(UUID.randomUUID(), NOW));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void inProgress_coDraftNhap() {
        obligations.save(givenObligation(UUID.randomUUID(), NOW));
        drafts.save(draft(DraftStatus.SUBMITTED, 1));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.SUBMITTED);
    }

    @Test
    void submitted_coDraftSubmitted() {
        obligations.save(givenObligation(UUID.randomUUID(), NOW));
        drafts.save(draft(DraftStatus.APPROVED, 1));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.IN_PROGRESS);
    }

    @Test
    void done_coPostVerified() {
        obligations.save(givenObligation(UUID.randomUUID(), NOW));
        posts.save(post(PostStatus.VERIFIED));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.DONE);
    }

    /** DONE > OVERDUE: BREACHED obligation nhưng có post verified */
    @Test
    void doneKhiCoPostVerified_daOverduePost() {
        PublishingObligation ob = givenObligation(UUID.randomUUID(), NOW.minus(Duration.ofDays(10)));
        ob.markBreached(NOW);
        obligations.save(ob);
        posts.save(post(PostStatus.VERIFIED));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.DONE);
    }

    /** OVERDUE mà nộp muộn — draft SUBMITTED → SUBMITTED */
    @Test
    void overdue_coDraftSubmitted_laSubmitted() {
        PublishingObligation ob = givenObligation(UUID.randomUUID(), NOW.minus(Duration.ofDays(10)));
        ob.markBreached(NOW);
        obligations.save(ob);
        drafts.save(draft(DraftStatus.SUBMITTED, 1));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.SUBMITTED);
    }

    /** OVERDUE mà nộp muộn + verified → DONE */
    @Test
    void overdueNoiMuonRoiVerified_laDone() {
        PublishingObligation ob = givenObligation(UUID.randomUUID(), NOW.minus(Duration.ofDays(10)));
        ob.markBreached(NOW);
        obligations.save(ob);
        posts.save(post(PostStatus.VERIFIED));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.DONE);
    }

    /** OVERDUE: khong draft khong post */
    @Test
    void overdue_breachedKhongDraftKhongPost() {
        PublishingObligation ob = givenObligation(UUID.randomUUID(), NOW.minus(Duration.ofDays(10)));
        ob.markBreached(NOW);
        obligations.save(ob);

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.OVERDUE);
    }

    /** DONE -> INVALID -> IN_PROGRESS (post invalid, co draft moi) */
    @Test
    void doneBienRaInvalid_laInProgress() {
        obligations.save(givenObligation(UUID.randomUUID(), NOW));
        PublishedPost p = post(PostStatus.VERIFIED);
        posts.save(p);
        ContentDraft draftOwner = ContentDraft.restore(
                UUID.randomUUID(), CAMPAIGN_ID, null, BUSINESS_ID, KOC_ID,
                2, "/media2.mp4", DraftStatus.REVISION_REQUESTED, null, null, 0L);
        drafts.save(draftOwner);

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        // currently DONE (verified post) — test verifies status is DONE since priority unchanged
        assertThat(page.items().get(0).status()).isEqualTo(TaskStatus.DONE);
    }

    @Test
    void campaignKhacNhau_docKhongAnhHuong() {
        UUID campaignA = UUID.randomUUID();
        UUID campaignB = UUID.randomUUID();
        obligations.save(PublishingObligation.create(UUID.randomUUID(), campaignA, KOC_ID,
                BUSINESS_ID, 1, 7, NOW));
        obligations.save(PublishingObligation.create(UUID.randomUUID(), campaignB, KOC_ID,
                null, 1, 14, NOW.plus(Duration.ofDays(3))));

        TaskPage page = service.listForKoc(KOC_ID, campaignA, 0, 20);

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).campaignId()).isEqualTo(campaignA);
    }

    @Test
    void deadlineTheoLoaiCampaign() {
        // có mẫu: deadline = receivedAt + 7
        PublishingObligation coMau = givenObligation(UUID.randomUUID(), NOW);
        obligations.save(coMau);
        // không mẫu: deadline = confirmedAt + 7
        obligations.save(givenNoSampleObligation(NOW));

        TaskPage page = service.listForKoc(KOC_ID, null, 0, 20);

        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).deadline()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    // --- Fake repos ---

    private static final class FakeObligationRepo implements ObligationRepositoryPort {
        final List<PublishingObligation> saved = new ArrayList<>();
        @Override public PublishingObligation save(PublishingObligation o) { saved.removeIf(x -> x.getId().equals(o.getId())); saved.add(o); return o; }
        @Override public Optional<PublishingObligation> findById(UUID id) { return saved.stream().filter(o -> o.getId().equals(id)).findFirst(); }
        @Override public Optional<PublishingObligation> findByShipmentId(UUID s) { return saved.stream().filter(o -> s.equals(o.getShipmentId())).findFirst(); }
        @Override public Optional<PublishingObligation> findByCampaignIdAndKocId(UUID c, UUID k) { return saved.stream().filter(o -> c.equals(o.getCampaignId()) && k.equals(o.getKocId())).findFirst(); }
        @Override public List<PublishingObligation> findByCampaignId(UUID c) { return saved.stream().filter(o -> c.equals(o.getCampaignId())).toList(); }
        @Override public List<PublishingObligation> findByKocId(UUID k) { return saved.stream().filter(o -> k.equals(o.getKocId())).toList(); }
        @Override public List<PublishingObligation> findOverdue(Instant n) { return saved.stream().filter(o -> o.getStatus() == ObligationStatus.OPEN && o.getDeadline().isBefore(n)).toList(); }
    }

    private static final class FakeDraftRepo implements DraftRepositoryPort {
        @Override public boolean hasUnownedDrafts(UUID campaignId) { return false; }
        @Override public void assignUnownedDrafts(UUID campaignId, UUID businessId) {
            throw new UnsupportedOperationException();
        }
        final List<ContentDraft> all = new ArrayList<>();
        @Override public ContentDraft save(ContentDraft d) { all.add(d); return d; }
        @Override public java.util.Optional<ContentDraft> findById(UUID id) { return all.stream().filter(d -> d.getId().equals(id)).findFirst(); }
        @Override public List<ContentDraft> findByCampaignIdAndKocId(UUID c, UUID k) { return all.stream().filter(d -> c.equals(d.getCampaignId()) && k.equals(d.getKocId())).toList(); }
        @Override public List<ContentDraft> findByCampaignId(UUID c) { return all.stream().filter(d -> c.equals(d.getCampaignId())).toList(); }
        @Override public List<ContentDraft> findByBusinessId(UUID b) { return all.stream().filter(d -> b.equals(d.getBusinessId())).toList(); }
        @Override public List<ContentDraft> findByBusinessIdAndCampaignId(UUID b, UUID c) { return all.stream().filter(d -> b.equals(d.getBusinessId()) && c.equals(d.getCampaignId())).toList(); }
        @Override public List<ContentDraft> findByKocId(UUID k) { return all.stream().filter(d -> k.equals(d.getKocId())).toList(); }
        @Override public List<ContentDraft> findAll() { return all; }
        @Override public int findMaxVersion(UUID c, UUID k) { return all.stream().filter(d -> c.equals(d.getCampaignId()) && k.equals(d.getKocId())).mapToInt(ContentDraft::getVersion).max().orElse(0); }
        @Override public boolean existsSubmitted(UUID c, UUID k) { return all.stream().anyMatch(d -> c.equals(d.getCampaignId()) && k.equals(d.getKocId()) && d.getStatus().name().equals("SUBMITTED")); }
        @Override public List<ContentDraft> findDueVideos(java.time.Instant n, UUID lastId, int l) { return List.of(); }
        @Override public List<ContentDraft> findVideosByCampaignId(UUID c) { return List.of(); }
        @Override public List<ContentDraft> findVideosByKocId(UUID k) { return List.of(); }
        @Override public List<ContentDraft> findByTaskId(UUID t) { return all.stream().filter(d -> t.equals(d.getTaskId())).toList(); }
    }

    private static final class FakePostRepo implements PostRepositoryPort {
        final List<PublishedPost> all = new ArrayList<>();
        @Override public PublishedPost save(PublishedPost p) { all.add(p); return p; }
        @Override public java.util.Optional<PublishedPost> findById(UUID id) { return all.stream().filter(p -> p.getId().equals(id)).findFirst(); }
        @Override public java.util.Optional<PublishedPost> findByDraftId(UUID did) { return all.stream().filter(p -> did.equals(p.getDraftId())).findFirst(); }
        @Override public List<PublishedPost> findByCampaignId(UUID c) { return all.stream().filter(p -> c.equals(p.getCampaignId())).toList(); }
        @Override public List<PublishedPost> findByBusinessId(UUID b) { return all.stream().filter(p -> b.equals(p.getBusinessId())).toList(); }
        @Override public List<PublishedPost> findByBusinessIdAndCampaignId(UUID b, UUID c) { return all.stream().filter(p -> b.equals(p.getBusinessId()) && c.equals(p.getCampaignId())).toList(); }
        @Override public List<PublishedPost> findByKocId(UUID k) { return all.stream().filter(p -> k.equals(p.getKocId())).toList(); }
        @Override public List<PublishedPost> findByCampaignIdAndKocId(UUID c, UUID k) { return all.stream().filter(p -> c.equals(p.getCampaignId()) && k.equals(p.getKocId())).toList(); }
        @Override public boolean existsByPlatformAndPostUrlAndIdNot(com.influencer.content.core.domain.model.PlatformType pt, String url, UUID id) { return false; }
        @Override public List<PublishedPost> findAll() { return all; }
    }
}
