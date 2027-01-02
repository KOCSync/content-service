package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.core.domain.model.FeedbackDecision;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Bản nháp nội dung: KOC nộp → Business review.
 *
 * <p>Gate BR-3.2: chỉ cho nộp khi campaign có sample_shipment cho KOC này
 * và lô hàng đã DELIVERED (chưa có shipment nào = campaign không gửi mẫu → không áp gate).</p>
 *
 * <p>BR-3.4: mỗi lần nộp là 1 row mới (version tăng dần) — không có endpoint xóa.</p>
 */
public class DraftService implements ManageDraftUseCase {

    private static final long MAX_VIDEO_BYTES = 200L * 1024 * 1024;
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final String VIDEO_MIME = "video/mp4";

    private final DraftRepositoryPort drafts;
    private final FeedbackRepositoryPort feedbacks;
    private final ShipmentRepositoryPort shipments;
    private final KocResolvePort kocResolve;
    private final CampaignAgreementPort agreements;
    private final CampaignOwnerPort campaignOwners;
    private final FileUploadServicePort fileUploadService;
    private final ContentAuditLogPort auditLog;
    private final Duration videoInactivityRetention;
    private final CampaignOpenGuard campaignGuard;

    public DraftService(DraftRepositoryPort drafts,
                        FeedbackRepositoryPort feedbacks,
                        ShipmentRepositoryPort shipments,
                        KocResolvePort kocResolve,
                        CampaignAgreementPort agreements,
                        CampaignOwnerPort campaignOwners,
                        FileUploadServicePort fileUploadService,
                        ContentAuditLogPort auditLog,
                        CampaignOpenGuard campaignGuard) {
        this(drafts, feedbacks, shipments, kocResolve, agreements, campaignOwners, fileUploadService,
                auditLog, campaignGuard, Duration.ofDays(90));
    }

    public DraftService(DraftRepositoryPort drafts,
                        FeedbackRepositoryPort feedbacks,
                        ShipmentRepositoryPort shipments,
                        KocResolvePort kocResolve,
                        CampaignAgreementPort agreements,
                        CampaignOwnerPort campaignOwners,
                        FileUploadServicePort fileUploadService,
                        ContentAuditLogPort auditLog,
                        CampaignOpenGuard campaignGuard,
                        Duration videoInactivityRetention) {
        this.drafts = drafts;
        this.feedbacks = feedbacks;
        this.shipments = shipments;
        this.kocResolve = kocResolve;
        this.agreements = agreements;
        this.campaignOwners = campaignOwners;
        this.fileUploadService = fileUploadService;
        this.auditLog = auditLog;
        this.videoInactivityRetention = videoInactivityRetention;
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
    }

    @Override
    public ContentDraft submitFromUpload(UUID callerUserId, SubmitFromUploadCommand command) {
        // Campaign đã dừng / kết thúc → chặn trước mọi kiểm khác.
        campaignGuard.assertOpen(command.campaignId());
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        assertSubmissionGates(command.campaignId(), kocId);

        FileUploadServicePort.UploadedFileInfo info = fileUploadService.getAttachedFile(
                command.fileId(), kocId, command.campaignId(), command.taskId());

        assertDraftFileAllowed(info);

        var latest = latestForTask(command.campaignId(), command.taskId(), kocId);
        ContentDraft saved = latest != null && latest.getStatus() == DraftStatus.REVISION_REQUESTED
                ? resubmit(callerUserId, latest, info.url(), command.fileId())
                : persistDraft(command.campaignId(), command.taskId(), kocId, info.url(), command.fileId(), callerUserId);
        try {
            fileUploadService.retainDraftFile(command.fileId(), saved);
        } catch (OperationNotPermittedException | VerificationTemporarilyUnavailableException e) {
            // The draft is committed. The next authorized preview retries attachment.
            System.getLogger(DraftService.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not retain the upload for draft " + saved.getId(), e);
        }
        return saved;
    }

    @Override
    public ContentDraft resubmit(UUID callerUserId, UUID previousDraftId, ResubmitCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft previous = requireDraft(previousDraftId);

        // Không để lộ draft của KOC khác: cùng semantics với một id không tồn tại.
        if (!kocId.equals(previous.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft: " + previousDraftId);
        }
        campaignGuard.assertOpen(previous.getCampaignId());
        return resubmit(callerUserId, previous, command.mediaUrl(), null);
    }

    private ContentDraft resubmit(UUID callerUserId, ContentDraft previous, String mediaUrl, UUID fileId) {
        if (previous.getStatus() != DraftStatus.REVISION_REQUESTED) {
            throw new ConflictException("Chỉ gửi lại được draft đang REVISION_REQUESTED");
        }

        var latest = latestForTask(previous.getCampaignId(), previous.getTaskId(), previous.getKocId());
        if (latest == null || !latest.getId().equals(previous.getId())) {
            throw new ConflictException("Chỉ draft version mới nhất mới được gửi lại");
        }
        if (drafts.existsByPreviousDraftId(previous.getId())) {
            throw new ConflictException("Draft này đã có bản gửi lại");
        }

        assertSubmissionGates(previous.getCampaignId(), previous.getKocId());
        if (hasPendingDraft(previous.getCampaignId(), previous.getTaskId(), previous.getKocId())) {
            throw new ConflictException("Còn draft đang chờ review — không thể gửi lại");
        }

        UUID businessId = campaignOwners.requireBusinessId(previous.getCampaignId());
        if (previous.getBusinessId() != null && !businessId.equals(previous.getBusinessId())) {
            throw new OperationNotPermittedException("Bản nháp thuộc doanh nghiệp khác");
        }
        int newVersion = drafts.findMaxVersion(previous.getCampaignId(), previous.getKocId()) + 1;
        ContentDraft replacement = ContentDraft.resubmit(
                previous, businessId, newVersion, mediaUrl, Instant.now());
        if (fileId != null) {
            replacement.referenceUpload(fileId);
        }
        replacement.recordVideoActivity(Instant.now(), videoInactivityRetention);
        ContentDraft saved = drafts.save(replacement);
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, saved.getId(),
                ContentAuditEventType.DRAFT_RESUBMITTED, previous.getStatus().name(),
                saved.getStatus().name(), callerUserId,
                ContentAuditLog.json("previousDraftId", previous.getId(),
                        "previousVersion", previous.getVersion(), "newVersion", saved.getVersion()),
                Instant.now()));
        return saved;
    }

    private void assertSubmissionGates(UUID campaignId, UUID kocId) {
        if (!agreements.existsJoined(campaignId, kocId)) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể nộp draft");
        }
        if (shipments.existsByCampaignIdAndKocId(campaignId, kocId)
                && !shipments.existsDeliveredByCampaignIdAndKocId(campaignId, kocId)) {
            throw new OperationNotPermittedException(
                    "BR-3.2: phải xác nhận đã nhận sản phẩm mẫu (receivedAt) trước khi nộp draft");
        }
    }

    /** Kiểm tra campaign có gửi mẫu ship cho KOC không — true = không gửi, không áp gate */
    private boolean noSampleRequired(UUID campaignId, UUID kocId) {
        return shipments.findFirstByCampaignIdAndKocId(campaignId, kocId).isEmpty();
    }

    /** Kiểm tra file từ upload-service khớp purpose (CONTENT_DRAFT = video, TASK_SUBMISSION = ảnh) */
    /** Kiểm định dạng / dung lượng tệp từ upload-service (dùng chung khi nộp và khi thay tệp). */
    static void assertDraftFileAllowed(FileUploadServicePort.UploadedFileInfo info) {
        String purpose = info.purpose();
        String mime = info.contentType() == null ? "" : info.contentType().toLowerCase(Locale.ROOT);
        long size = info.size();
        if ("CONTENT_DRAFT".equals(purpose)) {
            if (!VIDEO_MIME.equals(mime))
                throw new BadRequestException("Bản nháp video chỉ chấp nhận video/mp4");
            assertSize(size, MAX_VIDEO_BYTES, "Video tối đa 200 MB");
            return;
        }
        if ("TASK_SUBMISSION".equals(purpose)) {
            if (!"image/jpeg".equals(mime) && !"image/png".equals(mime))
                throw new BadRequestException("Ảnh bản nháp chỉ chấp nhận JPG, PNG");
            assertSize(size, MAX_IMAGE_BYTES, "Ảnh tối đa 10 MB");
            return;
        }
        throw new BadRequestException("Purpose không hợp lệ cho bản nháp: " + purpose);
    }

    private static void assertSize(long size, long max, String tooLargeMessage) {
        if (size <= 0)
            throw new BadRequestException("Không đọc được dung lượng file từ upload-service");
        if (size > max)
            throw new BadRequestException(tooLargeMessage);
    }

    @Override
    public DraftFeedback review(UUID businessId, UUID reviewerUserId, UUID draftId,
                                ReviewCommand command) {
        ContentDraft draft = requireDraft(draftId);
        if (businessId != null && !businessId.equals(draft.getBusinessId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu draft này");
        }
        // Campaign đã dừng / kết thúc → Business không duyệt / yêu cầu sửa được nữa.
        campaignGuard.assertOpen(draft.getCampaignId());
        if (command.decision() == null) {
            throw new BadRequestException("decision không được để trống");
        }
        DraftFeedback feedback = DraftFeedback.create(draftId, reviewerUserId,
                command.decision(), command.comment(), Instant.now());
        String statusFrom = draft.getStatus().name();
        draft.applyDecision(command.decision());
        draft.recordVideoActivity(Instant.now(), videoInactivityRetention);
        drafts.save(draft);
        auditLog.append(ContentAuditLog.append(draft.getBusinessId(), draft.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, draftId,
                ContentAuditEventType.DRAFT_REVIEWED, statusFrom, draft.getStatus().name(),
                reviewerUserId,
                ContentAuditLog.json("decision", command.decision()),
                Instant.now()));
        return feedbacks.save(feedback);
    }

    @Override
    public List<ContentDraft> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId) {
        // SEC-1 — lọc theo chủ sở hữu ngay ở SQL (koc_id / business_id).
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            List<ContentDraft> source = campaignId == null
                    ? drafts.findByKocId(kocId)
                    : drafts.findByCampaignIdAndKocId(campaignId, kocId);
            return source.stream()
                    .filter(draft -> kocId.equals(draft.getKocId()))
                    .sorted(Comparator.comparing(ContentDraft::getSubmittedAt).reversed())
                    .toList();
        }
        List<ContentDraft> source;
        if (businessId == null) {
            source = campaignId == null ? drafts.findAll() : drafts.findByCampaignId(campaignId);
        } else {
            if (campaignId != null && drafts.hasUnownedDrafts(campaignId)
                    && businessId.equals(campaignOwners.requireBusinessId(campaignId))) {
                drafts.assignUnownedDrafts(campaignId, businessId);
            }
            source = campaignId == null
                    ? drafts.findByBusinessId(businessId)
                    : drafts.findByBusinessIdAndCampaignId(businessId, campaignId);
        }
        return source.stream()
                .filter(draft -> businessId == null || businessId.equals(draft.getBusinessId()))
                .sorted(Comparator.comparing(ContentDraft::getSubmittedAt).reversed())
                .toList();
    }

    @Override
    public ContentDraft getById(UUID businessId, UUID callerUserId, boolean isKoc, UUID draftId) {
        ContentDraft draft = requireDraft(draftId);
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (!kocId.equals(draft.getKocId())) {
                throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
            }
            return draft;
        }
        if (businessId != null && !businessId.equals(draft.getBusinessId())) {
            throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
        }
        return draft;
    }

    @Override
    public List<DraftFeedback> feedbacksOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                           UUID draftId) {
        getById(businessId, callerUserId, isKoc, draftId);
        return feedbacks.findByDraftId(draftId);
    }

    private ContentDraft persistDraft(UUID campaignId, UUID taskId, UUID kocId,
                                       String mediaUrl, UUID fileId,
                                       UUID callerUserId) {
        var latest = latestForTask(campaignId, taskId, kocId);
        if (latest != null && latest.getStatus() == DraftStatus.REVISION_REQUESTED) {
            throw new ConflictException(
                    "Draft mới nhất đang yêu cầu sửa; hãy dùng POST /content-drafts/{id}/resubmit");
        }
        if (hasPendingDraft(campaignId, taskId, kocId)) {
            throw new ConflictException(
                    "Còn draft đang chờ review — chờ Business xử lý rồi mới nộp tiếp");
        }

        UUID businessId = campaignOwners.requireBusinessId(campaignId);

        ContentDraft draft = ContentDraft.create(
                campaignId, taskId, businessId, kocId,
                drafts.findMaxVersion(campaignId, kocId) + 1,
                mediaUrl, Instant.now());
        if (fileId != null) {
            draft.referenceUpload(fileId);
        }
        draft.recordVideoActivity(Instant.now(), videoInactivityRetention);
        ContentDraft saved = drafts.save(draft);
        auditLog.append(ContentAuditLog.append(businessId, kocId,
                ContentAuditLog.ENTITY_DRAFT, saved.getId(),
                ContentAuditEventType.DRAFT_SUBMITTED, null,
                saved.getStatus().name(), callerUserId,
                ContentAuditLog.json("campaignId", saved.getCampaignId()),
                Instant.now()));
        return saved;
    }

    @Override
    public DraftPreview preview(ContentDraft draft) {
        if (draft.isVideoDeleted()) {
            return null;   // job lưu trữ đã xoá tệp trên upload-service
        }
        UUID fileId = draft.getUploadFileId();
        if (fileId == null) {
            fileId = fileUploadService.legacyFileId(draft.getMediaUrl()).orElse(null);
        }
        if (fileId == null) {
            return null;
        }
        try {
            var file = fileUploadService.previewDraftFile(fileId, draft);
            return new DraftPreview(file.url(), file.contentType(), file.filename(), file.size());
        } catch (OperationNotPermittedException unavailable) {
            return null;
        }
    }

    private ContentDraft latestForTask(UUID campaignId, UUID taskId, UUID kocId) {
        return drafts.findByCampaignIdAndKocId(campaignId, kocId).stream()
                .filter(draft -> java.util.Objects.equals(taskId, draft.getTaskId()))
                .findFirst()
                .orElse(null);
    }

    private boolean hasPendingDraft(UUID campaignId, UUID taskId, UUID kocId) {
        return taskId == null ? drafts.existsSubmitted(campaignId, kocId) : drafts.existsSubmittedByTaskId(taskId);
    }

    private ContentDraft requireDraft(UUID draftId) {
        return drafts.findById(draftId)
                .orElseThrow(() -> new DraftNotFoundException("Không tìm thấy draft " + draftId));
    }
}
