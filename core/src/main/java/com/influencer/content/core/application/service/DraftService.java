package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.VirusScanPort;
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
import com.influencer.content.core.domain.service.FileValidator;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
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
    private static final Duration SIGNED_URL_TTL = Duration.ofMinutes(15);
    private static final Duration PRESIGN_TTL = Duration.ofMinutes(15);
    private static final String VIDEO_MIME = "video/mp4";

    private final DraftRepositoryPort drafts;
    private final FeedbackRepositoryPort feedbacks;
    private final ShipmentRepositoryPort shipments;
    private final KocResolvePort kocResolve;
    private final CampaignAgreementPort agreements;
    private final CampaignOwnerPort campaignOwners;
    private final FileStoragePort fileStorage;
    private final FileUploadServicePort fileUploadService;
    private final VirusScanPort virusScan;
    private final ContentAuditLogPort auditLog;
    private final Duration videoInactivityRetention;

    public DraftService(DraftRepositoryPort drafts,
                        FeedbackRepositoryPort feedbacks,
                        ShipmentRepositoryPort shipments,
                        KocResolvePort kocResolve,
                        CampaignAgreementPort agreements,
                        CampaignOwnerPort campaignOwners,
                        FileStoragePort fileStorage,
                        FileUploadServicePort fileUploadService,
                        VirusScanPort virusScan,
                        ContentAuditLogPort auditLog) {
        this(drafts, feedbacks, shipments, kocResolve, agreements, campaignOwners, fileStorage, fileUploadService, virusScan,
                auditLog, Duration.ofDays(90));
    }

    public DraftService(DraftRepositoryPort drafts,
                        FeedbackRepositoryPort feedbacks,
                        ShipmentRepositoryPort shipments,
                        KocResolvePort kocResolve,
                        CampaignAgreementPort agreements,
                        CampaignOwnerPort campaignOwners,
                        FileStoragePort fileStorage,
                        FileUploadServicePort fileUploadService,
                        VirusScanPort virusScan,
                        ContentAuditLogPort auditLog,
                        Duration videoInactivityRetention) {
        this.drafts = drafts;
        this.feedbacks = feedbacks;
        this.shipments = shipments;
        this.kocResolve = kocResolve;
        this.agreements = agreements;
        this.campaignOwners = campaignOwners;
        this.fileStorage = fileStorage;
        this.fileUploadService = fileUploadService;
        this.virusScan = virusScan;
        this.auditLog = auditLog;
        this.videoInactivityRetention = videoInactivityRetention;
    }

    @Override
    public ContentDraft submitFromUpload(UUID callerUserId, SubmitFromUploadCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        assertSubmissionGates(command.campaignId(), kocId);

        FileUploadServicePort.UploadedFileInfo info = fileUploadService.getAttachedFile(
                command.fileId(), kocId, command.campaignId(), command.taskId());

        assertDraftFileAllowed(info);

        var latest = latestForTask(command.campaignId(), command.taskId(), kocId);
        ContentDraft saved = latest != null && latest.getStatus() == DraftStatus.REVISION_REQUESTED
                ? resubmit(callerUserId, latest, info.url(), command.fileId())
                : persistDraft(command.campaignId(), command.taskId(), kocId, info.url(), 0, command.fileId(), callerUserId);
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
    public ContentDraft submit(UUID callerUserId, SubmitCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);

        // 1. Gate nghiệp vụ — không ghi file trước
        assertSubmissionGates(command.campaignId(), kocId);

        // 2. Validate file: định dạng, kích thước, magic bytes
        if (command.fileData() == null || command.fileData().length == 0) {
            throw new BadRequestException("File không được để trống");
        }
        if (command.fileData().length > MAX_VIDEO_BYTES) {
            throw new BadRequestException("Video tối đa 200MB");
        }
        String ext = command.filename() == null ? "" : command.filename().toLowerCase(Locale.ROOT);
        if (!ext.endsWith(".mp4")) {
            throw new BadRequestException("Chỉ chấp nhận file .mp4");
        }
        FileValidator.validateMp4(command.fileData(), command.filename());

        // 3. Virus scan
        VirusScanPort.ScanResult scan = virusScan.scan(command.fileData());
        if (scan.status() == VirusScanPort.Status.INFECTED) {
            throw new BadRequestException(
                    "Video chứa mã độc (" + scan.signature() + ") — bị từ chối");
        }

        // 4. Ghi file lên storage (legacy — video multipart)
        UUID draftId = UUID.randomUUID();
        String safeName = sanitizeFilename(command.filename());
        String relativePath = draftId + "/" + safeName;
        fileStorage.save(relativePath, new ByteArrayInputStream(command.fileData()), command.fileData().length);

        try {
            return persistDraft(command.campaignId(), command.taskId(), kocId,
                    relativePath, command.fileData().length, null, callerUserId);
        } catch (Exception e) {
            fileStorage.delete(relativePath);
            throw e;
        }
    }

    @Override
    public ContentDraft resubmit(UUID callerUserId, UUID previousDraftId, ResubmitCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft previous = requireDraft(previousDraftId);

        // Không để lộ draft của KOC khác: cùng semantics với một id không tồn tại.
        if (!kocId.equals(previous.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft: " + previousDraftId);
        }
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
    public ContentDraft uploadVideo(UUID callerUserId, UUID draftId, String filename,
                                     String contentType, byte[] fileData) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = requireDraft(draftId);
        if (!kocId.equals(draft.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
        }
        if (fileData == null || fileData.length == 0) {
            throw new BadRequestException("File video không được để trống");
        }
        if (fileData.length > MAX_VIDEO_BYTES) {
            throw new BadRequestException("Video tối đa 200MB");
        }
        String ext = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (!ext.endsWith(".mp4")) {
            throw new BadRequestException("Chỉ chấp nhận file .mp4");
        }
        // SEC-8 — validate chữ ký file (magic bytes), không tin extension/contentType.
        FileValidator.validateMp4(fileData, filename);
        // SEC-8 — quét mã độc (ClamAV); INFECTED chặn, ERROR/scan đang tắt bỏ qua.
        VirusScanPort.ScanResult scan = virusScan.scan(fileData);
        if (scan.status() == VirusScanPort.Status.INFECTED) {
            throw new BadRequestException(
                    "Video chứa mã độc (" + scan.signature() + ") — bị từ chối");
        }
        String safeName = sanitizeFilename(filename);
        String relativePath = draftId + "/" + safeName;

        // Xoá video cũ (nếu có) — tránh orphan file trên storage khi KOC thay video.
        String oldPath = draft.getVideoFilePath();
        if (oldPath != null && !oldPath.isBlank()) {
            fileStorage.delete(oldPath);
        }

        fileStorage.save(relativePath, new ByteArrayInputStream(fileData), fileData.length);

        draft.storeVideo(relativePath, fileData.length);
        draft.recordVideoActivity(Instant.now(), videoInactivityRetention);
        ContentDraft saved = drafts.save(draft);
        auditLog.append(ContentAuditLog.append(draft.getBusinessId(), kocId,
                ContentAuditLog.ENTITY_DRAFT, draftId,
                ContentAuditEventType.DRAFT_VIDEO_UPLOADED, null, null, callerUserId,
                ContentAuditLog.json("size", fileData.length),
                Instant.now()));
        return saved;
    }

    /** Cấp presigned PUT URL — client upload trực tiếp storage, không qua service. */
    @Override
    public VideoUploadUrlToken presignVideoUploadUrl(UUID callerUserId, UUID draftId, String filename) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = requireDraft(draftId);
        if (!kocId.equals(draft.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
        }
        if (draft.getStatus() == DraftStatus.APPROVED) {
            throw new ConflictException("Không thể upload video — draft đã được duyệt (APPROVED)");
        }
        String ext = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (!ext.endsWith(".mp4")) {
            throw new BadRequestException("Chỉ chấp nhận file .mp4");
        }
        // Token 8 hex + tên file sanitized — unique mỗi lần xin URL, xoá file cũ
        // KHÔNG đè object mới khi complete thất bại.
        String safeName = sanitizeFilename(filename);
        String relativePath = draftId + "/" + UUID.randomUUID().toString().substring(0, 8) + "-" + safeName;
        String url = fileStorage.presignPutUrl(relativePath, PRESIGN_TTL, VIDEO_MIME);
        if (url == null) {
            throw new OperationNotPermittedException(
                    "Presigned upload chỉ hỗ trợ S3/MinIO storage (STORAGE_TYPE=s3)");
        }
        return new VideoUploadUrlToken(url, relativePath, VIDEO_MIME,
                MAX_VIDEO_BYTES, PRESIGN_TTL.toSeconds());
    }

    /** Xác nhận presigned upload: HEAD size/MIME → magic bytes → ClamAV → ghi DB. */
    @Override
    public ContentDraft completeVideoUpload(UUID callerUserId, UUID draftId, String objectPath) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = requireDraft(draftId);
        if (!kocId.equals(draft.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
        }
        if (draft.getStatus() == DraftStatus.APPROVED) {
            throw new ConflictException("Không thể upload video — draft đã được duyệt (APPROVED)");
        }
        if (objectPath == null || !isOwnedUploadPath(draftId, objectPath)) {
            throw new BadRequestException("objectPath không hợp lệ — phải là token cấp ở bước upload-url");
        }

        FileStoragePort.StoredObjectInfo info = fileStorage.head(objectPath);
        if (info == null) {
            throw new BadRequestException(
                    "Chưa tìm thấy object trên storage — URL hết hạn hoặc đã PUT quen sai");
        }
        if (info.contentLength() <= 0 || info.contentLength() > MAX_VIDEO_BYTES) {
            fileStorage.delete(objectPath); // xoá object tạm
            throw new BadRequestException(
                    "Video tối đa 200MB (nhận được " + info.contentLength() + " bytes)");
        }
        String mime = info.contentType() == null ? "" : info.contentType().toLowerCase(Locale.ROOT);
        if (!VIDEO_MIME.equals(mime)) {
            fileStorage.delete(objectPath);
            throw new BadRequestException(
                    "Chỉ chấp nhận Content-Type video/mp4 (nhận được '" + info.contentType() + "')");
        }

        // SEC-8 — chữ ký MP4 đọc từ object thật (không tin client); sai → xoá object.
        try (InputStream headerIn = fileStorage.open(objectPath)) {
            byte[] header = headerIn.readNBytes(12);
            try {
                FileValidator.validateMp4(header, objectPath);
            } catch (BadRequestException badSignature) {
                fileStorage.delete(objectPath);
                throw badSignature;
            }
        } catch (java.io.IOException e) {
            fileStorage.delete(objectPath);
            throw new BadRequestException("Không đọc được object để kiểm tra chữ ký MP4");
        }

        // SEC-8 — quét ClamAV dạng stream (không load 200MB vào RAM); INFECTED → xoá object.
        try (InputStream scanIn = fileStorage.open(objectPath)) {
            VirusScanPort.ScanResult scan = virusScan.scan(scanIn);
            if (scan.status() == VirusScanPort.Status.INFECTED) {
                fileStorage.delete(objectPath);
                throw new BadRequestException(
                        "Video chứa mã độc (" + scan.signature() + ") — bị từ chối");
            }
        } catch (java.io.IOException e) {
            fileStorage.delete(objectPath);
            throw new BadRequestException("Lỗi đọc object khi quét mã độc");
        }

        String oldPath = draft.getVideoFilePath();
        draft.storeVideo(objectPath, info.contentLength());
        draft.recordVideoActivity(Instant.now(), videoInactivityRetention);
        if (oldPath != null && !oldPath.isBlank() && !oldPath.equals(objectPath)) {
            fileStorage.delete(oldPath); // upload mới xoá file cũ của cùng draft
        }
        ContentDraft saved = drafts.save(draft);
        auditLog.append(ContentAuditLog.append(draft.getBusinessId(), draft.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, draftId,
                ContentAuditEventType.DRAFT_VIDEO_UPLOADED, null, null, callerUserId,
                ContentAuditLog.json("size", info.contentLength(), "mode", "presigned"),
                Instant.now()));
        return saved;
    }

    /** Path được cấp ở presign: {draftId}/{token8}-{safe-name}.mp4 — client không PUT tự ý. */
    private static boolean isOwnedUploadPath(UUID draftId, String objectPath) {
        String prefix = draftId + "/";
        if (!objectPath.startsWith(prefix) || objectPath.contains("..")) {
            return false;
        }
        String name = objectPath.substring(prefix.length());
        return name.matches("[0-9a-fA-F]{8}-[a-z0-9._-]+\\.mp4");
    }

    @Override
    public ContentDraft deleteVideo(UUID callerUserId, UUID draftId) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = requireDraft(draftId);
        if (!kocId.equals(draft.getKocId())) {
            throw new DraftNotFoundException("Không tìm thấy draft " + draftId);
        }
        if (!draft.hasVideo()) {
            throw new BadRequestException("Draft chưa có video để xoá");
        }
        String path = draft.getVideoFilePath();
        draft.clearVideo();
        fileStorage.delete(path);
        ContentDraft saved = drafts.save(draft);
        auditLog.append(ContentAuditLog.append(draft.getBusinessId(), kocId,
                ContentAuditLog.ENTITY_DRAFT, draftId,
                ContentAuditEventType.DRAFT_VIDEO_DELETED, null, null, callerUserId,
                null, Instant.now()));
        return saved;
    }

    @Override
    public ContentDraft forceDeleteVideo(UUID draftId) {
        ContentDraft draft = requireDraft(draftId);
        if (!draft.hasVideo()) {
            throw new BadRequestException("Draft chưa có video để xoá");
        }
        String path = draft.getVideoFilePath();
        draft.clearVideoAnyStatus();
        fileStorage.delete(path);
        return drafts.save(draft);
    }

    @Override
    public DraftFeedback review(UUID businessId, UUID reviewerUserId, UUID draftId,
                                ReviewCommand command) {
        if (command.decision() == null) {
            throw new BadRequestException("decision không được để trống");
        }
        ContentDraft draft = requireDraft(draftId);
        if (businessId != null && !businessId.equals(draft.getBusinessId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu draft này");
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

    /** Đổi tên file an toàn — lowercase, không path separator. */
    private static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "video.mp4";
        }
        String base = filename.trim().toLowerCase(Locale.ROOT);
        int lastSlash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (lastSlash >= 0) {
            base = base.substring(lastSlash + 1);
        }
        return base.replaceAll("[^a-z0-9._-]", "_");
    }

    private ContentDraft persistDraft(UUID campaignId, UUID taskId, UUID kocId,
                                       String mediaUrl, long fileSize, UUID fileId,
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
        if (fileSize > 0) {
            draft.storeVideo(mediaUrl, fileSize);
        }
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
        if (draft.getVideoFilePath() != null && !draft.getVideoFilePath().isBlank()) {
            return new DraftPreview(fileStorage.getSignedUrl(draft.getVideoFilePath(), SIGNED_URL_TTL),
                    VIDEO_MIME, null, draft.getVideoFileSize());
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
