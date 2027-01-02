package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.DraftFileReplacementPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.FeedbackDecision;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DraftFileReplaceServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID OLD = UUID.randomUUID();
    private static final UUID NEW = UUID.randomUUID();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T03:00:00Z"), ZoneOffset.UTC);

    private final Map<UUID, ContentDraft> rows = new HashMap<>();
    private final List<String> calls = new ArrayList<>();
    private final FakeUploads uploads = new FakeUploads();
    private final List<DraftFileReplacementPort.FileReplacedEvent> events = new ArrayList<>();
    private final List<ContentAuditLog> audit = new ArrayList<>();
    private final KocResolvePort koc = userId -> USER.equals(userId) ? KOC : UUID.randomUUID();
    private final DraftFileReplacementPort replacement = (draft, event) -> {
        calls.add("save+outbox");
        events.add(event);
        rows.put(draft.getId(), draft);
        return draft;
    };
    /** Trạng thái campaign-service trả về; null = campaign-service lỗi / timeout. */
    private String campaignStatus = "ACTIVE";
    private final DraftFileReplaceService service = new DraftFileReplaceService(repo(), koc, uploads, replacement,
            audit::add, CLOCK, new CampaignOpenGuard(campaignId -> {
                if (campaignStatus == null) {
                    throw new VerificationTemporarilyUnavailableException("campaign-service timeout", null);
                }
                return campaignStatus;
            }));

    /** DraftRepositoryPort chỉ dùng findById. */
    private DraftRepositoryPort repo() {
        return (DraftRepositoryPort) Proxy.newProxyInstance(DraftRepositoryPort.class.getClassLoader(),
                new Class<?>[]{DraftRepositoryPort.class}, (p, m, args) -> {
                    if (m.getName().equals("findById")) {
                        return Optional.ofNullable(rows.get((UUID) args[0]));
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
    }

    private ContentDraft draft(UUID fileId) {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), KOC, 2, "https://old-signed", DraftStatus.SUBMITTED, Instant.now(), null, 0);
        if (fileId != null) {
            d.referenceUpload(fileId);
        }
        rows.put(d.getId(), d);
        return d;
    }

    @Test
    void replacesFileKeepsVersionAttachesBeforeEventAndAudits() {
        ContentDraft d = draft(OLD);

        ContentDraft saved = service.replaceFile(USER, d.getId(), NEW);

        assertThat(saved.getUploadFileId()).isEqualTo(NEW);
        assertThat(saved.getVersion()).isEqualTo(2);
        assertThat(saved.getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(saved.getMediaUrl()).isEqualTo("https://new-signed");
        assertThat(calls).containsExactly("attach " + NEW, "save+outbox");   // gắn tệp mới trước khi phát event
        var e = events.get(0);
        assertThat(e.oldFileId()).isEqualTo(OLD);
        assertThat(e.newFileId()).isEqualTo(NEW);
        assertThat(e.entityType()).isEqualTo("CONTENT_DRAFT");
        assertThat(e.entityId()).isEqualTo(d.getId());
        assertThat(e.ownerUserId()).isEqualTo(USER);
        assertThat(audit).extracting(ContentAuditLog::getEventType).containsExactly(ContentAuditEventType.DRAFT_FILE_REPLACED);

        // Gọi lại cùng tệp: không phát event lần 2
        service.replaceFile(USER, d.getId(), NEW);
        assertThat(events).hasSize(1);
    }

    @Test
    void onlyOwnerAndOnlyWhileWaitingForReview() {
        ContentDraft d = draft(OLD);
        assertThatThrownBy(() -> service.replaceFile(UUID.randomUUID(), d.getId(), NEW))
                .isInstanceOf(DraftNotFoundException.class);
        d.applyDecision(FeedbackDecision.REVISION_REQUESTED);
        assertThatThrownBy(() -> service.replaceFile(USER, d.getId(), NEW))
                .isInstanceOf(ConflictException.class).hasMessageContaining("phiên bản mới");
        ContentDraft legacy = draft(null);
        assertThatThrownBy(() -> service.replaceFile(USER, legacy.getId(), NEW))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("upload-service");
        assertThat(events).isEmpty();
    }

    @Test
    void newFileMustBeSameKindAndValid() {
        ContentDraft d = draft(OLD);
        uploads.oldPurpose = "CONTENT_DRAFT";
        uploads.newInfo = new FileUploadServicePort.UploadedFileInfo(NEW, "https://new-signed", "a.jpg", "image/jpeg",
                1024, "TASK_SUBMISSION");
        assertThatThrownBy(() -> service.replaceFile(USER, d.getId(), NEW))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("cùng loại");

        uploads.newInfo = new FileUploadServicePort.UploadedFileInfo(NEW, "https://new-signed", "a.mp4", "video/mp4",
                0, "CONTENT_DRAFT");
        assertThatThrownBy(() -> service.replaceFile(USER, d.getId(), NEW))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("dung lượng");
        assertThat(events).isEmpty();
        assertThat(calls).doesNotContain("attach " + NEW);

        // Không đọc được tệp cũ (đã hết hạn / upload-service lỗi): vẫn thay, upload-service tự kiểm khi xoá
        uploads.oldUnreadable = true;
        uploads.newInfo = new FileUploadServicePort.UploadedFileInfo(NEW, "https://new-signed", "b.mp4", "video/mp4",
                2048, "CONTENT_DRAFT");
        assertThat(service.replaceFile(USER, d.getId(), NEW).getUploadFileId()).isEqualTo(NEW);
    }

    @Test
    void campaignDaDungHoacKetThuc_khongThayTep422_campaignServiceLoi503() {
        ContentDraft d = draft(OLD);
        for (String status : List.of("CANCELLED", "COMPLETED")) {
            campaignStatus = status;
            assertThatThrownBy(() -> service.replaceFile(USER, d.getId(), NEW))
                    .isInstanceOf(CampaignClosedException.class).hasMessage("Chiến dịch đã dừng/kết thúc");
        }
        campaignStatus = null;
        assertThatThrownBy(() -> service.replaceFile(USER, d.getId(), NEW))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThat(calls).isEmpty();
        assertThat(events).isEmpty();
        assertThat(d.getUploadFileId()).isEqualTo(OLD);

        campaignStatus = "ACTIVE";
        assertThat(service.replaceFile(USER, d.getId(), NEW).getUploadFileId()).isEqualTo(NEW);
    }

    private final class FakeUploads implements FileUploadServicePort {
        String oldPurpose = "TASK_SUBMISSION";
        boolean oldUnreadable;
        UploadedFileInfo newInfo = new UploadedFileInfo(NEW, "https://new-signed", "anh.jpg", "image/jpeg", 81_920,
                "TASK_SUBMISSION");

        @Override
        public UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId) {
            assertThat(kocId).isEqualTo(KOC);
            return newInfo;
        }

        @Override
        public void retainDraftFile(UUID fileId, ContentDraft draft) {
            calls.add("attach " + fileId);
        }

        @Override
        public UploadedFileInfo previewDraftFile(UUID fileId, ContentDraft draft) {
            if (oldUnreadable) {
                throw new OperationNotPermittedException("File không tìm thấy trên upload-service");
            }
            return new UploadedFileInfo(fileId, "https://old-signed", "old", "image/png", 10, oldPurpose);
        }

        @Override
        public Optional<UUID> legacyFileId(String mediaUrl) {
            return Optional.empty();
        }
    }
}
