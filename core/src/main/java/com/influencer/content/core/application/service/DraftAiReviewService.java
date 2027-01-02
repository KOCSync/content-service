package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.AiContentCheckPort;
import com.influencer.content.core.application.port.out.DraftAiReviewRepositoryPort;
import com.influencer.content.core.application.port.out.DraftBriefPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftAiReview;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * AI kiểm tra bản nháp: dựng checklist từ mô tả nhiệm vụ + brand guideline, gửi koc-scoring kèm link ký tới tệp
 * trên upload-service, lưu kết quả. Không đổi trạng thái bản nháp — business vẫn duyệt cuối.
 */
public class DraftAiReviewService implements DraftAiReviewUseCase {

    static final String ACTOR = "content-service:ai-review";
    /** Job bên AI quá lâu không xong (worker chết / mất job) → báo lỗi để KOC chạy lại. */
    static final Duration STALE_AFTER = Duration.ofMinutes(30);
    private static final Set<String> PLATFORMS = Set.of("facebook", "instagram", "tiktok", "youtube");
    private static final String DEFAULT_PLATFORM = "tiktok";

    private final ManageDraftUseCase drafts;
    private final DraftAiReviewRepositoryPort reviews;
    private final DraftBriefPort briefs;
    private final FileUploadServicePort uploads;
    private final AiContentCheckPort ai;
    private final Clock clock;
    private final CampaignOpenGuard campaignGuard;

    public DraftAiReviewService(ManageDraftUseCase drafts, DraftAiReviewRepositoryPort reviews, DraftBriefPort briefs,
                                FileUploadServicePort uploads, AiContentCheckPort ai, Clock clock,
                                CampaignOpenGuard campaignGuard) {
        this.campaignGuard = Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.drafts = Objects.requireNonNull(drafts, "drafts");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.briefs = Objects.requireNonNull(briefs, "briefs");
        this.uploads = Objects.requireNonNull(uploads, "uploads");
        this.ai = Objects.requireNonNull(ai, "ai");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public View start(UUID callerUserId, boolean isKoc, UUID draftId) {
        if (!isKoc) {
            throw new OperationNotPermittedException("Chỉ KOC chủ bản nháp mới chạy AI kiểm tra");
        }
        ContentDraft draft = drafts.getById(null, callerUserId, true, draftId);   // kiểm chủ bản nháp
        campaignGuard.assertOpen(draft.getCampaignId());   // campaign dừng/kết thúc → 422, lỗi gọi → 503
        if (!ai.isConfigured()) {
            throw new VerificationTemporarilyUnavailableException("AI kiểm tra chưa được bật trên hệ thống", null);
        }
        UUID fileId = currentFile(draft);
        if (fileId == null) {
            throw new BadRequestException("Bản nháp này không nộp qua upload-service nên chưa gửi AI kiểm tra được");
        }
        var latest = reviews.findLatestByDraftId(draftId).filter(r -> r.isFor(fileId));
        if (latest.isPresent() && latest.get().isPending()) {
            return view(refresh(latest.get()), draftId, fileId);
        }
        long used = reviews.countByDraftIdForFile(draftId, fileId);
        if (used >= MAX_RUNS_PER_DRAFT) {
            throw new ConflictException("Tệp này đã dùng hết " + MAX_RUNS_PER_DRAFT
                    + " lượt AI kiểm tra — thay tệp hoặc nộp phiên bản mới để kiểm tiếp");
        }

        DraftBriefPort.Brief brief = briefs.brief(draft.getCampaignId(), draft.getTaskId());
        List<DraftAiReview.Criterion> checklist = AiChecklistBuilder.build(brief.taskDescription(),
                brief.brandGuidelines());
        if (checklist.isEmpty()) {
            throw new BadRequestException("Nhiệm vụ và chiến dịch chưa có mô tả / brand guideline để AI đối chiếu");
        }
        var file = uploads.aiReviewDraftFile(fileId, draft);
        int runNo = (int) reviews.countByDraftId(draftId) + 1;   // đánh số theo bản nháp, submissionId không trùng
        String submissionId = "draft-" + draftId + "-" + runNo;
        var submitted = ai.submit(submissionId, draftId, draft.getCampaignId(), draft.getKocId(),
                platform(brief.platform()), file.url(), brief.campaignName(), checklist);
        Instant now = clock.instant();
        // Kết quả luôn lấy qua GET (kể cả khi AI xong ngay) → tạo ở trạng thái chờ rồi refresh
        DraftAiReview.Status initial = status(submitted.status()) == DraftAiReview.Status.PROCESSING
                ? DraftAiReview.Status.PROCESSING : DraftAiReview.Status.QUEUED;
        DraftAiReview review = reviews.save(DraftAiReview.create(draftId, draft.getCampaignId(), draft.getKocId(),
                draft.getBusinessId(), fileId, runNo, submissionId, submitted.jobId(), checklist, initial, now,
                "koc:" + callerUserId));
        if (!"queued".equalsIgnoreCase(submitted.status()) && !"processing".equalsIgnoreCase(submitted.status())) {
            review = refresh(review);
        }
        return view(review, draftId, fileId);
    }

    @Override
    public View latest(UUID callerBusinessId, UUID callerUserId, boolean isKoc, UUID draftId) {
        ContentDraft draft = drafts.getById(callerBusinessId, callerUserId, isKoc, draftId);   // kiểm quyền xem
        UUID fileId = currentFile(draft);
        // Đã thay tệp → kết quả của tệp cũ không còn đúng với bản nháp hiện tại
        var latest = reviews.findLatestByDraftId(draftId).filter(r -> r.isFor(fileId));
        return view(latest.map(this::refresh).orElse(null), draftId, fileId);
    }

    private UUID currentFile(ContentDraft draft) {
        return draft.getUploadFileId() != null ? draft.getUploadFileId()
                : uploads.legacyFileId(draft.getMediaUrl()).orElse(null);
    }

    /** Lần chạy đang dở → hỏi AI; lỗi tạm thời giữ nguyên trạng thái, lần sau hỏi tiếp. */
    private DraftAiReview refresh(DraftAiReview review) {
        if (!review.isPending()) {
            return review;
        }
        Instant now = clock.instant();
        if (review.getCreatedAt() != null && review.getCreatedAt().plus(STALE_AFTER).isBefore(now)) {
            review.fail("AI không trả kết quả sau " + STALE_AFTER.toMinutes() + " phút — chạy lại", now, ACTOR);
            return reviews.save(review);
        }
        if (!ai.isConfigured()) {
            return review;
        }
        AiContentCheckPort.JobResult result;
        try {
            result = ai.get(review.getJobId());
        } catch (VerificationTemporarilyUnavailableException unavailable) {
            return review;
        }
        if (result.notFound()) {
            review.fail("Không còn tìm thấy lượt kiểm tra bên AI — chạy lại", now, ACTOR);
            return reviews.save(review);
        }
        DraftAiReview.Status next = status(result.status());
        if (next == review.getStatus()) {
            return review;
        }
        review.track(next, result.verdict(), result.engine(), result.summary(), result.outcomes(),
                result.error() == null ? null : "AI không kiểm được tệp này", now, ACTOR);
        return reviews.save(review);
    }

    private View view(DraftAiReview review, UUID draftId, UUID fileId) {
        long used = fileId == null ? reviews.countByDraftId(draftId) : reviews.countByDraftIdForFile(draftId, fileId);
        return new View(review, used, MAX_RUNS_PER_DRAFT);
    }

    static DraftAiReview.Status status(String aiStatus) {
        return switch (aiStatus == null ? "" : aiStatus.toLowerCase(Locale.ROOT)) {
            case "done" -> DraftAiReview.Status.DONE;
            case "failed" -> DraftAiReview.Status.FAILED;
            case "processing" -> DraftAiReview.Status.PROCESSING;
            default -> DraftAiReview.Status.QUEUED;
        };
    }

    static String platform(String campaignPlatform) {
        String p = campaignPlatform == null ? "" : campaignPlatform.toLowerCase(Locale.ROOT);
        return PLATFORMS.contains(p) ? p : DEFAULT_PLATFORM;
    }
}
