package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ReplaceDraftFileUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftFileReplacementPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/**
 * Thay tệp bản nháp đang chờ duyệt:
 * kiểm chủ + trạng thái → kiểm tệp mới (đúng chủ / chiến dịch / nhiệm vụ, định dạng, dung lượng, cùng loại tệp cũ)
 * → gắn tệp mới vào bản nháp → lưu bản nháp + outbox event (1 transaction) → upload-service xoá tệp cũ.
 */
public class DraftFileReplaceService implements ReplaceDraftFileUseCase {

    /** entityType upload-service dùng khi gắn tệp vào bản nháp (UploadServiceAdapter.AttachDraft). */
    static final String ENTITY_TYPE = "CONTENT_DRAFT";

    private final DraftRepositoryPort drafts;
    private final KocResolvePort kocResolve;
    private final FileUploadServicePort uploads;
    private final DraftFileReplacementPort replacement;
    private final ContentAuditLogPort auditLog;
    private final Clock clock;
    private final CampaignOpenGuard campaignGuard;

    public DraftFileReplaceService(DraftRepositoryPort drafts, KocResolvePort kocResolve, FileUploadServicePort uploads,
                                   DraftFileReplacementPort replacement, ContentAuditLogPort auditLog, Clock clock,
                                   CampaignOpenGuard campaignGuard) {
        this.drafts = Objects.requireNonNull(drafts, "drafts");
        this.kocResolve = Objects.requireNonNull(kocResolve, "kocResolve");
        this.uploads = Objects.requireNonNull(uploads, "uploads");
        this.replacement = Objects.requireNonNull(replacement, "replacement");
        this.auditLog = Objects.requireNonNull(auditLog, "auditLog");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.campaignGuard = Objects.requireNonNull(campaignGuard, "campaignGuard");
    }

    @Override
    public ContentDraft replaceFile(UUID callerUserId, UUID draftId, UUID newFileId) {
        if (newFileId == null) {
            throw new BadRequestException("fileId không được để trống");
        }
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = drafts.findById(draftId)
                .filter(d -> kocId.equals(d.getKocId()))
                .orElseThrow(() -> new DraftNotFoundException("Không tìm thấy draft " + draftId));
        // Campaign đã dừng / kết thúc → không thay tệp bản nháp nữa.
        campaignGuard.assertOpen(draft.getCampaignId());
        if (draft.getStatus() != DraftStatus.SUBMITTED) {
            throw new ConflictException("Chỉ thay tệp được khi bản nháp đang chờ duyệt — hãy nộp phiên bản mới");
        }
        UUID oldFileId = draft.getUploadFileId() != null ? draft.getUploadFileId()
                : uploads.legacyFileId(draft.getMediaUrl()).orElse(null);
        if (oldFileId == null) {
            throw new BadRequestException("Bản nháp này không nộp qua upload-service nên không thay tệp được");
        }
        if (oldFileId.equals(newFileId)) {
            return draft;   // gọi lại cùng tệp
        }

        var info = uploads.getAttachedFile(newFileId, kocId, draft.getCampaignId(), draft.getTaskId());
        DraftService.assertDraftFileAllowed(info);
        String oldPurpose = purposeOf(oldFileId, draft);
        if (oldPurpose != null && !oldPurpose.equals(info.purpose())) {
            throw new BadRequestException("Chỉ thay được bằng cùng loại tệp (video thay video, ảnh thay ảnh)");
        }
        // Gắn tệp mới vào bản nháp TRƯỚC khi phát event: upload-service chỉ xoá tệp cũ khi tệp mới đã gắn đúng bản nháp
        uploads.retainDraftFile(newFileId, draft);

        String oldStatus = draft.getStatus().name();
        draft.replaceUpload(newFileId, info.url());
        var event = new DraftFileReplacementPort.FileReplacedEvent(UUID.randomUUID(), oldFileId, newFileId,
                ENTITY_TYPE, draftId, callerUserId, clock.instant());
        ContentDraft saved = replacement.saveWithEvent(draft, event);
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, saved.getId(), ContentAuditEventType.DRAFT_FILE_REPLACED,
                oldStatus, saved.getStatus().name(), callerUserId,
                ContentAuditLog.json("version", saved.getVersion(), "oldFileId", oldFileId, "newFileId", newFileId),
                clock.instant()));
        return saved;
    }

    /** Purpose của tệp cũ; không đọc được (đã xoá / upload-service lỗi) → null, để upload-service tự kiểm khi xoá. */
    private String purposeOf(UUID oldFileId, ContentDraft draft) {
        try {
            return uploads.previewDraftFile(oldFileId, draft).purpose();
        } catch (OperationNotPermittedException | VerificationTemporarilyUnavailableException unreadable) {
            return null;
        }
    }
}
