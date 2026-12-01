package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PostCaptionPort;
import com.influencer.content.core.application.port.out.PostEngagementAuditPort;
import com.influencer.content.core.application.port.out.PostEngagementAuditRepositoryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostEngagementAudit;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import org.junit.jupiter.api.Test;

import java.time.Clock;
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

/** Audit AI: quyền chạy/xem, throttle 1 giờ, AI chưa cấu hình, gom dữ liệu, cập nhật trạng thái job. */
class EngagementAuditServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID OTHER_BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String POST_URL = "https://www.tiktok.com/@koc/video/111222333";

    private final FakePostRepo posts = new FakePostRepo();
    private final FakePerformanceRepo performance = new FakePerformanceRepo();
    private final FakeAuditRepo audits = new FakeAuditRepo();
    private final FakeAi ai = new FakeAi();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final AdjustableClock clock = new AdjustableClock(NOW);

    private EngagementAuditService service() {
        return new EngagementAuditService(posts, performance, PostCaptionPort.NO_OP, audits, ai, kocResolve, clock);
    }

    private PublishedPost givenPost() {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        post.confirmPublish(POST_URL, NOW);
        posts.rows.put(post.getId(), post);
        performance.saved.add(PostPerformanceSnapshot.createManualRefresh(post.getId(), KOC_ID, CAMPAIGN_ID,
                /**/ 1000, 50, 8, 3, NOW));
        return post;
    }

    @Test
    void businessDungTenant_duocChayVaGuiDuLieu() {
        PublishedPost post = givenPost();

        var view = service().start(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.audit()).isNotNull();
        assertThat(view.audit().getStatus()).isEqualTo(PostEngagementAudit.Status.QUEUED);
        assertThat(ai.lastRequest).isNotNull();
        assertThat(ai.lastRequest.postUrl()).isEqualTo(POST_URL);
        assertThat(ai.lastRequest.current().views()).isEqualTo(1000);
        assertThat(ai.lastRequest.series()).hasSize(1);
    }

    @Test
    void businessKhacTenant_biChan() {
        PublishedPost post = givenPost();

        assertThatThrownBy(() -> service().start(USER_ID, OTHER_BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void moderator_duocChayTrenBaiCuaNguoiKhac() {
        PublishedPost post = givenPost();

        var view = service().start(USER_ID, null, false, true, post.getId());

        assertThat(view.audit()).isNotNull();
        assertThat(ai.submitted).isEqualTo(1);
    }

    @Test
    void aiChuaCauHinh_traSys002() {
        PublishedPost post = givenPost();
        ai.configured = false;

        assertThatThrownBy(() -> service().start(USER_ID, BUSINESS_ID, false, false, post.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void ketQuaConMoi_trong1Gio_khongGoiAiLai() {
        PublishedPost post = givenPost();
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());
        int submittedAfterFirst = ai.submitted;

        clock.advance(java.time.Duration.ofMinutes(10));
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(ai.submitted).isEqualTo(submittedAfterFirst);
    }

    @Test
    void qua1Gio_choChayLai() {
        PublishedPost post = givenPost();
        ai.jobStatus = "done";
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());
        clock.advance(java.time.Duration.ofMinutes(61));

        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(ai.submitted).isEqualTo(2);
        assertThat(audits.rows).hasSize(2);
    }

    @Test
    void kocXemKetQuaCuaBaiMinh() {
        PublishedPost post = givenPost();
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());

        var view = service().latest(USER_ID, null, true, false, post.getId());

        assertThat(view.audit()).isNotNull();
    }

    @Test
    void kocXemBaiNguoiKhac_biChan() {
        PublishedPost post = givenPost();
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());
        FakeKocResolve other = new FakeKocResolve(USER_ID, UUID.randomUUID());
        var svc = new EngagementAuditService(posts, performance, PostCaptionPort.NO_OP, audits, ai, other, clock);

        assertThatThrownBy(() -> svc.latest(USER_ID, null, true, false, post.getId()))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void chuaCoLanDanhGia_traNull() {
        PublishedPost post = givenPost();

        var view = service().latest(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.audit()).isNull();
    }

    @Test
    void jobDone_capNhatDiemVaRuiRo() {
        PublishedPost post = givenPost();
        ai.jobStatus = "done";
        ai.botRisk = PostEngagementAudit.BotRisk.HIGH;
        ai.score = 87;
        ai.reasons = List.of(new PostEngagementAudit.Reason("COMMENT_RATE_SPIKE", "3x baseline", "high"));

        var view = service().start(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.audit().getStatus()).isEqualTo(PostEngagementAudit.Status.DONE);
        assertThat(view.audit().getBotRisk()).isEqualTo(PostEngagementAudit.BotRisk.HIGH);
        assertThat(view.audit().getScore()).isEqualTo(87);
        assertThat(view.audit().getReasons()).hasSize(1);
    }

    @Test
    void jobNotFound_danhDauFailed() {
        PublishedPost post = givenPost();
        service().start(USER_ID, BUSINESS_ID, false, false, post.getId());
        ai.notFound = true;

        // Lan doc ket qua tiep theo moi hoi AI -> 404 => FAILED
        var view = service().latest(USER_ID, BUSINESS_ID, false, false, post.getId());

        assertThat(view.audit().getStatus()).isEqualTo(PostEngagementAudit.Status.FAILED);
    }

    // ---------- fakes ----------

    private static final class AdjustableClock extends Clock {
        private Instant now;

        AdjustableClock(Instant now) {
            this.now = now;
        }

        void advance(java.time.Duration duration) {
            now = now.plus(duration);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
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

        @Override public List<PublishedPost> findByCampaignId(UUID campaignId) { return List.of(); }
        @Override public List<PublishedPost> findByBusinessId(UUID businessId) { return List.of(); }
        @Override public List<PublishedPost> findByBusinessIdAndCampaignId(UUID b, UUID c) { return List.of(); }
        @Override public List<PublishedPost> findByKocId(UUID kocId) { return List.of(); }
        @Override public List<PublishedPost> findByCampaignIdAndKocId(UUID c, UUID k) { return List.of(); }
        @Override public boolean existsByPlatformAndPostUrlAndIdNot(PlatformType p, String u, UUID i) { return false; }
        @Override public List<PublishedPost> findAll() { return List.copyOf(rows.values()); }
    }

    private static final class FakePerformanceRepo implements PostPerformanceRepositoryPort {
        final List<PostPerformanceSnapshot> saved = new ArrayList<>();

        @Override public void save(PostPerformanceSnapshot snapshot) { saved.add(snapshot); }

        @Override public List<PostPerformanceSnapshot> findByPostId(UUID postId) {
            return saved.stream().filter(s -> s.getPostId().equals(postId)).toList();
        }
    }

    private static final class FakeAuditRepo implements PostEngagementAuditRepositoryPort {
        final List<PostEngagementAudit> rows = new ArrayList<>();

        @Override public PostEngagementAudit save(PostEngagementAudit audit) {
            rows.removeIf(r -> r.getId().equals(audit.getId()));
            rows.add(audit);
            return audit;
        }

        @Override public Optional<PostEngagementAudit> findLatestByPostId(UUID postId) {
            return rows.stream().filter(r -> r.getPostId().equals(postId))
                    .max(java.util.Comparator.comparing(PostEngagementAudit::getRunNo));
        }

        @Override public Optional<PostEngagementAudit> findByJobId(String jobId) {
            return rows.stream().filter(r -> jobId.equals(r.getJobId())).findFirst();
        }

        @Override public long countByPostId(UUID postId) {
            return rows.stream().filter(r -> r.getPostId().equals(postId)).count();
        }

        @Override public List<PostEngagementAudit> findPending(int limit) {
            return rows.stream().filter(PostEngagementAudit::isPending).limit(limit).toList();
        }
    }

    private static final class FakeAi implements PostEngagementAuditPort {
        boolean configured = true;
        int submitted;
        AuditRequest lastRequest;
        String jobStatus = "queued";
        PostEngagementAudit.BotRisk botRisk;
        Integer score;
        List<PostEngagementAudit.Reason> reasons = List.of();
        boolean notFound;

        @Override public boolean isConfigured() { return configured; }

        @Override public Submitted submit(AuditRequest request) {
            submitted++;
            lastRequest = request;
            return new Submitted("job-" + submitted, jobStatus);
        }

        @Override public JobResult get(String jobId) {
            return new JobResult(jobStatus, "review", "gemini", "gemini-2.0-flash", "summary",
                    botRisk, score, reasons, null, notFound);
        }
    }
}
