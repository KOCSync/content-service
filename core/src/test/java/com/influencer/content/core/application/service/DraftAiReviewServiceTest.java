package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.AiContentCheckPort;
import com.influencer.content.core.application.port.out.DraftAiReviewRepositoryPort;
import com.influencer.content.core.application.port.out.DraftBriefPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftAiReview;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DraftAiReviewServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID BIZ = UUID.randomUUID();
    private static final UUID CAMPAIGN = UUID.randomUUID();
    private static final UUID TASK = UUID.randomUUID();
    private static final UUID FILE = UUID.randomUUID();

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-29T03:00:00Z"));
    private final ContentDraft draft = draftWithFile();
    private final FakeReviews reviews = new FakeReviews();
    private final FakeAi ai = new FakeAi();
    private final FakeBriefs briefs = new FakeBriefs();
    private final FakeUploads uploads = new FakeUploads();
    private final String[] campaignStatus = {"ACTIVE"};
    private final CampaignOpenGuard guard = new CampaignOpenGuard(id -> campaignStatus[0]);
    private final DraftAiReviewService service = new DraftAiReviewService(drafts(draft), reviews, briefs, uploads,
            ai, clock, guard);

    private static ContentDraft draftWithFile() {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), CAMPAIGN, TASK, BIZ, KOC, 1, null,
                DraftStatus.SUBMITTED, Instant.parse("2026-11-29T02:00:00Z"), null, 0);
        d.referenceUpload(FILE);
        return d;
    }

    /** Chỉ getById: KOC chủ (userId == USER) hoặc business đúng chiến dịch. */
    private static ManageDraftUseCase drafts(ContentDraft draft) {
        return (ManageDraftUseCase) Proxy.newProxyInstance(ManageDraftUseCase.class.getClassLoader(),
                new Class<?>[]{ManageDraftUseCase.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getById")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    UUID businessId = (UUID) args[0];
                    UUID userId = (UUID) args[1];
                    boolean isKoc = (boolean) args[2];
                    if (!draft.getId().equals(args[3]) || (isKoc && !USER.equals(userId))
                            || (!isKoc && businessId != null && !businessId.equals(draft.getBusinessId()))) {
                        throw new DraftNotFoundException("Không tìm thấy draft");
                    }
                    return draft;
                });
    }

    @Test
    void startBuildsChecklistFromTaskAndGuidelineAndSubmitsLongLivedLink() {
        var view = service.start(USER, true, draft.getId());

        DraftAiReview r = view.review();
        assertThat(r.getStatus()).isEqualTo(DraftAiReview.Status.QUEUED);
        assertThat(r.getRunNo()).isEqualTo(1);
        assertThat(r.getChecklist()).extracting(DraftAiReview.Criterion::id, DraftAiReview.Criterion::group)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("T1", "task"),
                        org.assertj.core.groups.Tuple.tuple("T2", "task"),
                        org.assertj.core.groups.Tuple.tuple("G1", "guideline"));
        assertThat(ai.submitted).hasSize(1);
        FakeAi.Call call = ai.submitted.get(0);
        assertThat(call.submissionId()).isEqualTo("draft-" + draft.getId() + "-1");
        assertThat(call.platform()).isEqualTo("tiktok");
        assertThat(call.mediaUrl()).isEqualTo("https://cdn.example/ai-1h");
        assertThat(call.brandContext()).isEqualTo("Son Maycreate Tết");
        assertThat(uploads.aiCalls).isEqualTo(1);
        assertThat(view.runsUsed()).isEqualTo(1);
        assertThat(view.runsLimit()).isEqualTo(DraftAiReviewUseCase.MAX_RUNS_PER_DRAFT);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void campaignDaDungHoacKetThuc_khongGuiAi(String status) {
        campaignStatus[0] = status;
        assertThatThrownBy(() -> service.start(USER, true, draft.getId()))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(ai.submitted).isEmpty();
        assertThat(uploads.aiCalls).isZero();
        // Xem kết quả cũ vẫn được
        assertThat(service.latest(null, USER, true, draft.getId()).review()).isNull();
    }

    @Test
    void campaignServiceLoi_tra503_khongGuiAi() {
        var broken = new DraftAiReviewService(drafts(draft), reviews, briefs, uploads, ai, clock,
                new CampaignOpenGuard(id -> {
                    throw new VerificationTemporarilyUnavailableException("down", null);
                }));
        assertThatThrownBy(() -> broken.start(USER, true, draft.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThat(ai.submitted).isEmpty();
    }

    @Test
    void khongPhaiChuBanNhap_van404_truocKhiKiemCampaign() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var counted = new DraftAiReviewService(drafts(draft), reviews, briefs, uploads, ai, clock,
                new CampaignOpenGuard(id -> {
                    calls.incrementAndGet();
                    return "CANCELLED";
                }));
        assertThatThrownBy(() -> counted.start(UUID.randomUUID(), true, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);
        assertThat(calls).hasValue(0);
    }

    @Test
    void pendingRunIsReusedAndLatestPollsAiUntilDone() {
        service.start(USER, true, draft.getId());
        service.start(USER, true, draft.getId());                  // đang chạy dở → không gửi AI lần 2
        assertThat(ai.submitted).hasSize(1);

        ai.next = new AiContentCheckPort.JobResult("done", "needs_review", "gemini", "KOC swatch son", List.of(
                new DraftAiReview.Outcome("T1", "pass", "gemini (visual)",
                        List.of(new DraftAiReview.Evidence("visual", "KOC thoa son", "00:14"))),
                new DraftAiReview.Outcome("T2", "uncertain", null, List.of())), null, false);
        // Business của chiến dịch xem được kết quả
        var view = service.latest(BIZ, UUID.randomUUID(), false, draft.getId());
        DraftAiReview r = view.review();
        assertThat(r.getStatus()).isEqualTo(DraftAiReview.Status.DONE);
        assertThat(r.getEngine()).isEqualTo("gemini");
        assertThat(r.passedCount()).isEqualTo(1);
        assertThat(r.getOutcomes().get(0).evidence().get(0).timestamp()).isEqualTo("00:14");

        // Xong rồi → không hỏi AI nữa
        int gets = ai.gets;
        service.latest(BIZ, UUID.randomUUID(), false, draft.getId());
        assertThat(ai.gets).isEqualTo(gets);
    }

    @Test
    void replacedFileHidesOldResultAndGetsItsOwnRuns() {
        service.start(USER, true, draft.getId());
        ai.next = new AiContentCheckPort.JobResult("done", "pass", "gemini", null, List.of(), null, false);
        assertThat(service.latest(null, USER, true, draft.getId()).review().getFileId()).isEqualTo(FILE);

        UUID replaced = UUID.randomUUID();
        draft.replaceUpload(replaced, "https://cdn.example/new");          // KOC thay tệp
        var view = service.latest(BIZ, UUID.randomUUID(), false, draft.getId());
        assertThat(view.review()).isNull();                                // kết quả tệp cũ không còn đúng
        assertThat(view.runsUsed()).isZero();

        DraftAiReview second = service.start(USER, true, draft.getId()).review();
        assertThat(second.getFileId()).isEqualTo(replaced);
        assertThat(second.getRunNo()).isEqualTo(2);                         // submissionId không trùng lượt cũ
        assertThat(ai.submitted.get(1).submissionId()).isEqualTo("draft-" + draft.getId() + "-2");
    }

    @Test
    void runLimitPerDraft() {
        for (int i = 0; i < DraftAiReviewUseCase.MAX_RUNS_PER_DRAFT; i++) {
            service.start(USER, true, draft.getId());
            ai.next = new AiContentCheckPort.JobResult("done", "pass", "gemini", null, List.of(), null, false);
            service.latest(null, USER, true, draft.getId());
            clock.plus(Duration.ofMinutes(1));
        }
        assertThat(reviews.rows).extracting(DraftAiReview::getRunNo).containsExactlyInAnyOrder(1, 2, 3);
        assertThatThrownBy(() -> service.start(USER, true, draft.getId()))
                .isInstanceOf(ConflictException.class).hasMessageContaining("hết 3 lượt");
    }

    @Test
    void accessRulesAndPreconditions() {
        assertThatThrownBy(() -> service.start(USER, false, draft.getId()))
                .isInstanceOf(OperationNotPermittedException.class);           // business không tự chạy
        assertThatThrownBy(() -> service.start(UUID.randomUUID(), true, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);                   // KOC khác
        assertThatThrownBy(() -> service.latest(UUID.randomUUID(), UUID.randomUUID(), false, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);                   // business khác

        briefs.brief = new DraftBriefPort.Brief("C", "  ", null, "Task", "\n- \n");
        assertThatThrownBy(() -> service.start(USER, true, draft.getId()))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("chưa có mô tả");

        ContentDraft legacy = ContentDraft.restore(UUID.randomUUID(), CAMPAIGN, TASK, BIZ, KOC, 1, "https://x/y",
                DraftStatus.SUBMITTED, Instant.now(), "minio/path.mp4", 10);
        var legacyService = new DraftAiReviewService(drafts(legacy), reviews, new FakeBriefs(), uploads, ai, clock,
                guard);
        assertThatThrownBy(() -> legacyService.start(USER, true, legacy.getId()))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("upload-service");

        var off = new DraftAiReviewService(drafts(draft), reviews, new FakeBriefs(), uploads,
                AiContentCheckPort.NOT_CONFIGURED, clock, guard);
        assertThatThrownBy(() -> off.start(USER, true, draft.getId()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThat(service.latest(null, USER, true, draft.getId()).review()).isNull();
    }

    @Test
    void aiUnavailableKeepsPendingStaleOrLostJobFails() {
        service.start(USER, true, draft.getId());
        ai.getError = new VerificationTemporarilyUnavailableException("down", null);
        assertThat(service.latest(null, USER, true, draft.getId()).review().isPending()).isTrue();

        ai.getError = null;
        ai.next = new AiContentCheckPort.JobResult(null, null, null, null, List.of(), null, true);
        DraftAiReview lost = service.latest(null, USER, true, draft.getId()).review();
        assertThat(lost.getStatus()).isEqualTo(DraftAiReview.Status.FAILED);
        assertThat(lost.getError()).contains("chạy lại");

        service.start(USER, true, draft.getId());                  // chạy lại được sau khi lỗi
        clock.plus(DraftAiReviewService.STALE_AFTER.plusMinutes(1));
        ai.next = new AiContentCheckPort.JobResult("processing", null, null, null, List.of(), null, false);
        DraftAiReview stale = service.latest(null, USER, true, draft.getId()).review();
        assertThat(stale.getStatus()).isEqualTo(DraftAiReview.Status.FAILED);

        service.start(USER, true, draft.getId());
        ai.next = new AiContentCheckPort.JobResult("failed", null, null, null, List.of(), "input: video lỗi", false);
        DraftAiReview failed = service.latest(null, USER, true, draft.getId()).review();
        assertThat(failed.getStatus()).isEqualTo(DraftAiReview.Status.FAILED);
        assertThat(failed.getError()).isEqualTo("AI không kiểm được tệp này");   // không lộ lỗi nội bộ của AI
    }

    @Test
    void checklistBuilderSplitsLinesBulletsAndLongText() {
        String desc = """
                - Quay video review 30–60 giây
                * Có cảnh thoa son lên môi
                1. Có cảnh thoa son lên môi
                ok
                """;
        String longLine = "Câu một nói về sản phẩm. ".repeat(20);
        var list = AiChecklistBuilder.build(desc, longLine);
        assertThat(list).extracting(DraftAiReview.Criterion::text)
                .startsWith("Quay video review 30–60 giây", "Có cảnh thoa son lên môi");
        assertThat(list).filteredOn(c -> c.group().equals("task")).hasSize(2);   // trùng + quá ngắn bị bỏ
        assertThat(list).filteredOn(c -> c.group().equals("guideline")).hasSizeGreaterThan(1)
                .allMatch(c -> c.text().length() <= AiChecklistBuilder.MAX_TEXT);
        String many = String.join("\n", java.util.stream.IntStream.range(0, 15).mapToObj(i -> "Ý số " + i).toList());
        assertThat(AiChecklistBuilder.build(many, null)).hasSize(AiChecklistBuilder.MAX_PER_GROUP);
        assertThat(DraftAiReviewService.platform("INSTAGRAM")).isEqualTo("instagram");
        assertThat(DraftAiReviewService.platform("ZALO")).isEqualTo("tiktok");
    }

    // ------------------------------------------------------------------ fakes

    private static final class FakeReviews implements DraftAiReviewRepositoryPort {
        final List<DraftAiReview> rows = new ArrayList<>();

        @Override
        public DraftAiReview save(DraftAiReview review) {
            rows.removeIf(r -> r.getId().equals(review.getId()));
            rows.add(review);
            return review;
        }

        @Override
        public Optional<DraftAiReview> findLatestByDraftId(UUID draftId) {
            return rows.stream().filter(r -> r.getDraftId().equals(draftId))
                    .max(Comparator.comparing(DraftAiReview::getRunNo));
        }

        @Override
        public long countByDraftId(UUID draftId) {
            return rows.stream().filter(r -> r.getDraftId().equals(draftId)).count();
        }

        @Override
        public long countByDraftIdForFile(UUID draftId, UUID fileId) {
            return rows.stream().filter(r -> r.getDraftId().equals(draftId) && r.isFor(fileId)).count();
        }
    }

    private static final class FakeAi implements AiContentCheckPort {
        record Call(String submissionId, String platform, String mediaUrl, String brandContext,
                    List<DraftAiReview.Criterion> criteria) {
        }

        final List<Call> submitted = new ArrayList<>();
        JobResult next = new JobResult("queued", null, null, null, List.of(), null, false);
        RuntimeException getError;
        int gets;

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public Submitted submit(String submissionId, UUID draftId, UUID campaignId, UUID kocId, String platform,
                                String mediaUrl, String brandContext, List<DraftAiReview.Criterion> criteria) {
            submitted.add(new Call(submissionId, platform, mediaUrl, brandContext, criteria));
            return new Submitted("job-" + submitted.size(), "queued");
        }

        @Override
        public JobResult get(String jobId) {
            gets++;
            if (getError != null) {
                throw getError;
            }
            return next;
        }
    }

    private static final class FakeBriefs implements DraftBriefPort {
        Brief brief = new Brief("Son Maycreate Tết", "Swatch đủ 6 màu trên môi, ánh sáng tự nhiên.", null,
                "Video review", "Quay video review 30–60 giây\nCó cảnh thoa son lên môi");

        @Override
        public Brief brief(UUID campaignId, UUID taskId) {
            return brief;
        }
    }

    private static final class FakeUploads implements FileUploadServicePort {
        int aiCalls;

        @Override
        public UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void retainDraftFile(UUID fileId, ContentDraft draft) {
        }

        @Override
        public UploadedFileInfo previewDraftFile(UUID fileId, ContentDraft draft) {
            return new UploadedFileInfo(fileId, "https://cdn.example/preview-5m", "v.mp4", "video/mp4", 1, "CONTENT_DRAFT");
        }

        @Override
        public UploadedFileInfo aiReviewDraftFile(UUID fileId, ContentDraft draft) {
            aiCalls++;
            return new UploadedFileInfo(fileId, "https://cdn.example/ai-1h", "v.mp4", "video/mp4", 1, "CONTENT_DRAFT");
        }

        @Override
        public Optional<UUID> legacyFileId(String mediaUrl) {
            return Optional.empty();
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void plus(Duration d) {
            now = now.plus(d);
        }

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
