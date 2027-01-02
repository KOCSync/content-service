package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.FeedbackDecision;
import com.influencer.content.core.domain.model.SampleShipment;
import com.influencer.content.core.domain.model.ShipmentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SEC-1 — ngan truy cap cheo doanh nghiep cho draft:
 * - list/getById loc theo businessId (BUSINESS) va kocId (KOC).
 * - review cross-business tra 403; getById cross tra 404.
 * - submit suy businessId tu shipment (BR-8.3).
 */
class DraftServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BUSINESS_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private final FakeDraftRepo drafts = new FakeDraftRepo();
    private final FakeFeedbackRepo feedbacks = new FakeFeedbackRepo();
    private final FakeShipmentRepo shipments = new FakeShipmentRepo();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final FakeAgreementPort agreements = new FakeAgreementPort();
    private final FakeFileUploadService fileUploadService = new FakeFileUploadService();
    private final FakeAuditLog auditLog = new FakeAuditLog();

    /** Trạng thái campaign-service trả về; null = campaign-service lỗi / timeout. */
    private String campaignStatus = "ACTIVE";
    private final List<UUID> statusChecks = new ArrayList<>();

    private ManageDraftUseCase service() {
        return new DraftService(drafts, feedbacks, shipments, kocResolve, agreements, campaignId -> BUSINESS_ID,
                fileUploadService, auditLog, new CampaignOpenGuard(campaignId -> {
                    statusChecks.add(campaignId);
                    if (campaignStatus == null) {
                        throw new VerificationTemporarilyUnavailableException(
                                "Chưa kiểm tra được trạng thái chiến dịch, vui lòng thử lại sau", null);
                    }
                    return campaignStatus;
                }));
    }

    private ContentDraft givenDraft(UUID businessId, UUID kocId) {
        ContentDraft draft = ContentDraft.create(CAMPAIGN_ID, null, businessId, kocId, 1,
                "https://cdn.example.com/draft.mp4", NOW);
        drafts.save(draft);
        return draft;
    }

    // ===== list — loc theo tenant =====

    @Test
    void list_businessChu_thayDraft() {
        givenDraft(BUSINESS_ID, KOC_ID);

        assertThat(service().list(BUSINESS_ID, USER_ID, false, null)).hasSize(1);
    }

    @Test
    void list_businessKhac_khongThayDraft() {
        givenDraft(BUSINESS_ID, KOC_ID);

        assertThat(service().list(UUID.randomUUID(), USER_ID, false, null)).isEmpty();
    }

    @Test
    void list_admin_khongLocThayTatCa() {
        givenDraft(BUSINESS_ID, KOC_ID);

        assertThat(service().list(null, USER_ID, false, null)).hasSize(1);
    }

    @Test
    void list_kocChu_thayDraft() {
        givenDraft(BUSINESS_ID, KOC_ID);

        assertThat(service().list(null, USER_ID, true, null)).hasSize(1);
    }

    @Test
    void list_kocKhac_khongThayDraft() {
        givenDraft(BUSINESS_ID, KOC_ID);
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThat(service().list(null, USER_ID, true, null)).isEmpty();
    }

    // ===== getById — cross tra 404 (an ton tai) =====

    @Test
    void getById_businessChu_pass() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThat(service().getById(BUSINESS_ID, USER_ID, false, draft.getId()).getId())
                .isEqualTo(draft.getId());
    }

    @Test
    void getById_businessKhac_tra404() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().getById(UUID.randomUUID(), USER_ID, false, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);
    }

    @Test
    void getById_kocKhac_tra404() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().getById(null, USER_ID, true, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);
    }

    // ===== review — cross tra 403 =====

    @Test
    void review_businessChu_pass() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        DraftFeedback feedback = service().review(BUSINESS_ID, USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "dep"));

        assertThat(feedback.getDecision()).isEqualTo(FeedbackDecision.APPROVED);
        assertThat(drafts.rows.get(draft.getId()).getStatus()).isEqualTo(DraftStatus.APPROVED);
    }

    @Test
    void review_businessKhac_tra403() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().review(UUID.randomUUID(), USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "dep")))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(drafts.rows.get(draft.getId()).getStatus()).isEqualTo(DraftStatus.SUBMITTED);
    }

    @Test
    void review_admin_khongLocTenant_pass() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        service().review(null, USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "dep"));

        assertThat(drafts.rows.get(draft.getId()).getStatus()).isEqualTo(DraftStatus.APPROVED);
    }

    // ===== feedbacksOf — gate qua getById =====

    @Test
    void feedbacksOf_businessKhac_tra404() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().feedbacksOf(UUID.randomUUID(), USER_ID, false,
                draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);
    }

    // ===== submit — suy businessId tu shipment (BR-8.3) =====

    @Test
    void submit_coShipment_suyBusinessIdTuShipment() {
        SampleShipment shipment = SampleShipment.create(CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                "Son moi", 1, 7, NOW);
        shipment.markShipped("VN1", NOW);
        shipment.markDelivered(NOW);
        shipments.save(shipment);

        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID()));

        assertThat(draft.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(draft.getKocId()).isEqualTo(KOC_ID);
    }

    @Test
    void submitWithoutShipment_assignsVerifiedCampaignOwner() {
        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID()));

        assertThat(draft.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(service().list(BUSINESS_ID, USER_ID, false, CAMPAIGN_ID)).containsExactly(draft);
    }

    @Test
    void listCampaign_repairsOnlyUnownedDraftsForVerifiedBusiness() {
        ContentDraft old = givenDraft(null, KOC_ID);
        UUID otherBusiness = UUID.randomUUID();
        ContentDraft other = givenDraft(otherBusiness, KOC_ID);

        assertThat(service().list(otherBusiness, USER_ID, false, CAMPAIGN_ID)).containsExactly(other);
        assertThat(drafts.findById(old.getId()).orElseThrow().getBusinessId()).isNull();
        assertThat(service().list(BUSINESS_ID, USER_ID, false, CAMPAIGN_ID))
                .extracting(ContentDraft::getId).containsExactly(old.getId());
        assertThat(service().list(BUSINESS_ID, USER_ID, false, CAMPAIGN_ID))
                .extracting(ContentDraft::getId).containsExactly(old.getId());
        assertThat(drafts.findById(other.getId()).orElseThrow().getBusinessId()).isEqualTo(otherBusiness);
        var decision = new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, null);
        assertThatThrownBy(() -> service().review(otherBusiness, USER_ID, old.getId(), decision))
                .isInstanceOf(OperationNotPermittedException.class);
        service().review(BUSINESS_ID, USER_ID, old.getId(), decision);
        assertThat(drafts.findById(old.getId()).orElseThrow().getStatus()).isEqualTo(DraftStatus.APPROVED);
    }

    @Test
    void submit_coShipmentChuaDelivered_biChanBR32() {
        shipments.save(SampleShipment.create(CAMPAIGN_ID, BUSINESS_ID, KOC_ID, "Son moi",
                1, 7, NOW));

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID())))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void resubmit_hopLe_taoVersionMoiVaKhongCopyVideo() {
        UUID taskId = UUID.randomUUID();
        ContentDraft previous = ContentDraft.create(CAMPAIGN_ID, taskId, BUSINESS_ID, KOC_ID, 1,
                "https://cdn.example.com/old.mp4", NOW);
        previous.storeVideo(previous.getId() + "/old.mp4", 123);
        drafts.save(previous);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa lại"));

        ContentDraft result = service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4"));

        assertThat(result.getPreviousDraftId()).isEqualTo(previous.getId());
        assertThat(result.getVersion()).isEqualTo(2);
        assertThat(result.getCampaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(result.getTaskId()).isEqualTo(taskId);
        assertThat(result.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(result.getKocId()).isEqualTo(KOC_ID);
        assertThat(result.getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(result.getMediaUrl()).isEqualTo("https://cdn.example.com/new.mp4");
        assertThat(result.hasVideo()).isFalse();
        assertThat(auditLog.logs.get(auditLog.logs.size() - 1).getEventType())
                .isEqualTo(com.influencer.content.core.domain.model.ContentAuditEventType.DRAFT_RESUBMITTED);
        assertThat(auditLog.logs.get(auditLog.logs.size() - 1).getPayloadSummary())
                .contains(previous.getId().toString(), "\"previousVersion\":\"1\"", "\"newVersion\":\"2\"");
    }

    @Test
    void resubmit_mediaUrlTrong_biChan() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa"));

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("  ")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void resubmit_kocKhac_tra404() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa"));
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4")))
                .isInstanceOf(DraftNotFoundException.class);
    }

    @Test
    void resubmit_saiTrangThai_tra409() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void resubmit_draftCuHoacDaResubmit_tra409() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa"));
        service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4"));

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/again.mp4")))
                .isInstanceOf(ConflictException.class);
    }

    // ===== bỏ lưu video trên pod =====

    @Test
    void preview_draftCuChiCoVideoTrenPod_khongCoPreview() {
        ContentDraft legacy = givenDraft(BUSINESS_ID, KOC_ID);
        legacy.storeVideo(legacy.getId() + "/old.mp4", 100);
        drafts.save(legacy);

        assertThat(service().preview(legacy)).isNull();
    }

    @Test
    void preview_draftCoFileUpload_layTuUploadService() {
        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID()));

        var preview = service().preview(draft);
        assertThat(preview).isNotNull();
        assertThat(preview.url()).isEqualTo("https://cdn.example.com/task_image.jpg");
        assertThat(preview.contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void preview_tepDaBiJobLuuTruXoa_khongCoPreview() {
        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID()));
        draft.markVideoDeleted(java.time.Instant.now());

        assertThat(service().preview(draft)).isNull();
    }

    // ===== submitFromUpload =====

    @Test
    void submitFromUpload_taskSubmission_imageOk() {
        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID()));

        assertThat(draft.getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(draft.getMediaUrl()).isEqualTo("https://cdn.example.com/task_image.jpg");
        assertThat(draft.getBusinessId()).isEqualTo(BUSINESS_ID);
    }

    @Test
    void submitFromUpload_afterRevision_linksNewVersionToTheSameTask() {
        UUID taskId = UUID.randomUUID();
        ContentDraft previous = drafts.save(ContentDraft.create(
                CAMPAIGN_ID, taskId, BUSINESS_ID, KOC_ID, 1, "https://example.invalid/old.png", NOW));
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "Bổ sung cảnh"));
        drafts.save(ContentDraft.create(CAMPAIGN_ID, UUID.randomUUID(), BUSINESS_ID,
                KOC_ID, 2, "https://example.invalid/other.png", NOW));

        ContentDraft replacement = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, taskId, UUID.randomUUID()));

        assertThat(replacement.getPreviousDraftId()).isEqualTo(previous.getId());
        assertThat(replacement.getTaskId()).isEqualTo(taskId);
        assertThat(replacement.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(replacement.getVersion()).isEqualTo(3);
    }

    @Test
    void submitFromUpload_taiLieuPdf_biTuChoi() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/doc.pdf",
                "doc.pdf", "application/pdf", 500000, "TASK_SUBMISSION");

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chỉ chấp nhận JPG, PNG");
    }

    @Test
    void submitFromUpload_anhQua10MB_biTuChoi() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/big.jpg",
                "big.jpg", "image/jpeg", 11L * 1024 * 1024, "TASK_SUBMISSION");

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("tối đa 10 MB");
    }

    @Test
    void submitFromUpload_khongCoDungLuong_baoLoiRieng() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/a.jpg",
                "a.jpg", "image/jpeg", 0, "TASK_SUBMISSION");

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Không đọc được dung lượng");
    }

    @Test
    void submitFromUpload_videoKhongCoDungLuong_baoLoiRieng() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/d.mp4",
                "d.mp4", "video/mp4", 0, "CONTENT_DRAFT");

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Không đọc được dung lượng");
    }

    @Test
    void submitFromUpload_videoMp4_contentDraft_ok() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/draft.mp4",
                "draft.mp4", "video/mp4", 50L * 1024 * 1024, "CONTENT_DRAFT");

        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID()));

        assertThat(draft.getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(draft.getMediaUrl()).isEqualTo("https://cdn.example.com/draft.mp4");
    }

    @Test
    void submitFromUpload_videoKhacMp4_biTuChoi() {
        var fake = (FakeFileUploadService) fileUploadService;
        fake.nextInfo = new FileUploadServicePort.UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/draft.mov",
                "draft.mov", "video/quicktime", 50L * 1024 * 1024, "CONTENT_DRAFT");

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chỉ chấp nhận video/mp4");
    }

    // ===== fakes =====


    // ===== campaign đã dừng / kết thúc → chặn nộp, nộp lại, duyệt =====

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void submit_campaignDaDungHoacKetThuc_tra422TruocMoiKiemKhac(String status) {
        campaignStatus = status;
        UUID unknownUser = UUID.randomUUID();   // nếu kiểm KOC trước sẽ ra 403, không phải 422

        assertThatThrownBy(() -> service().submitFromUpload(unknownUser,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID())))
                .isInstanceOf(CampaignClosedException.class)
                .hasMessage("Chiến dịch đã dừng/kết thúc");
        assertThat(drafts.rows).isEmpty();
        assertThat(auditLog.logs).isEmpty();
        assertThat(statusChecks).containsExactly(CAMPAIGN_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "READY_TO_RECRUIT"})
    void submit_campaignChuaDung_pass(String status) {
        campaignStatus = status;

        ContentDraft draft = service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID()));

        assertThat(draft.getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(statusChecks).containsExactly(CAMPAIGN_ID);
    }

    @Test
    void submit_campaignServiceLoi_khongChoQua503() {
        campaignStatus = null;

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, null, UUID.randomUUID())))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class)
                .hasMessageContaining("trạng thái chiến dịch");
        assertThat(drafts.rows).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void submitFromUpload_thayBanYeuCauSua_campaignDaDung_tra422(String status) {
        UUID taskId = UUID.randomUUID();
        ContentDraft previous = ContentDraft.create(CAMPAIGN_ID, taskId, BUSINESS_ID, KOC_ID, 1,
                "https://cdn.example.com/old.mp4", NOW);
        drafts.save(previous);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa lại"));
        campaignStatus = status;

        assertThatThrownBy(() -> service().submitFromUpload(USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN_ID, taskId, UUID.randomUUID())))
                .isInstanceOf(CampaignClosedException.class);
        assertThat(drafts.rows).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void resubmit_campaignDaDung_tra422(String status) {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa lại"));
        campaignStatus = status;

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4")))
                .isInstanceOf(CampaignClosedException.class);
        assertThat(drafts.rows).hasSize(1);
        assertThat(drafts.rows.get(previous.getId()).getStatus()).isEqualTo(DraftStatus.REVISION_REQUESTED);
    }

    @Test
    void resubmit_campaignServiceLoi_khongChoQua503() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa lại"));
        campaignStatus = null;

        assertThatThrownBy(() -> service().resubmit(USER_ID, previous.getId(),
                new ManageDraftUseCase.ResubmitCommand("https://cdn.example.com/new.mp4")))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThat(drafts.rows).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void review_campaignDaDung_tra422VaGiuNguyenBanNhap(String status) {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        campaignStatus = status;

        for (FeedbackDecision decision : List.of(FeedbackDecision.APPROVED, FeedbackDecision.REVISION_REQUESTED)) {
            assertThatThrownBy(() -> service().review(BUSINESS_ID, USER_ID, draft.getId(),
                    new ManageDraftUseCase.ReviewCommand(decision, "ok")))
                    .isInstanceOf(CampaignClosedException.class);
        }
        // decision null cũng ra 422: kiểm trạng thái campaign đứng trước kiểm dữ liệu
        assertThatThrownBy(() -> service().review(BUSINESS_ID, USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(null, "ok")))
                .isInstanceOf(CampaignClosedException.class);
        assertThat(drafts.rows.get(draft.getId()).getStatus()).isEqualTo(DraftStatus.SUBMITTED);
        assertThat(feedbacks.rows).isEmpty();
        assertThat(auditLog.logs).isEmpty();
    }

    @Test
    void review_campaignServiceLoi_khongChoQua503() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        campaignStatus = null;

        assertThatThrownBy(() -> service().review(BUSINESS_ID, USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "ok")))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThat(drafts.rows.get(draft.getId()).getStatus()).isEqualTo(DraftStatus.SUBMITTED);
    }

    @Test
    void review_businessKhac_tra403TruocKhiGoiCampaignService() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        campaignStatus = "CANCELLED";

        assertThatThrownBy(() -> service().review(UUID.randomUUID(), USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "ok")))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(statusChecks).isEmpty();
    }

    @Test
    void docDuLieu_campaignDaDung_vanDocDuoc() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        campaignStatus = "CANCELLED";

        assertThat(service().getById(BUSINESS_ID, USER_ID, false, draft.getId())).isNotNull();
        assertThat(service().list(null, USER_ID, true, CAMPAIGN_ID)).hasSize(1);
        assertThat(service().feedbacksOf(BUSINESS_ID, USER_ID, false, draft.getId())).isEmpty();
        assertThat(statusChecks).isEmpty();
    }

    // ===== Fakes =====

    private static final class FakeDraftRepo implements DraftRepositoryPort {
        final Map<UUID, ContentDraft> rows = new HashMap<>();

        @Override public ContentDraft save(ContentDraft draft) { rows.put(draft.getId(), draft); return draft; }
        @Override public Optional<ContentDraft> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public List<ContentDraft> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream().filter(d -> campaignId.equals(d.getCampaignId())
                    && kocId.equals(d.getKocId()))
                    .sorted(java.util.Comparator.comparingInt(ContentDraft::getVersion).reversed())
                    .toList();
        }
        @Override public List<ContentDraft> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(d -> campaignId.equals(d.getCampaignId())).toList();
        }
        @Override public List<ContentDraft> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(d -> businessId.equals(d.getBusinessId())).toList();
        }
        @Override public List<ContentDraft> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(d -> businessId.equals(d.getBusinessId())
                    && campaignId.equals(d.getCampaignId())).toList();
        }
        @Override public boolean hasUnownedDrafts(UUID campaignId) {
            return findByCampaignId(campaignId).stream().anyMatch(d -> d.getBusinessId() == null);
        }
        @Override public void assignUnownedDrafts(UUID campaignId, UUID businessId) {
            for (ContentDraft d : findByCampaignId(campaignId)) {
                if (d.getBusinessId() == null) {
                    save(ContentDraft.restore(d.getId(), d.getCampaignId(), d.getTaskId(), businessId,
                            d.getKocId(), d.getVersion(), d.getMediaUrl(), d.getStatus(), d.getSubmittedAt(),
                            d.getVideoFilePath(), d.getVideoFileSize(), d.getPreviousDraftId()));
                }
            }
        }
        @Override public List<ContentDraft> findByKocId(UUID kocId) {
            return rows.values().stream().filter(d -> kocId.equals(d.getKocId())).toList();
        }
        @Override public List<ContentDraft> findAll() { return new ArrayList<>(rows.values()); }
        @Override public int findMaxVersion(UUID campaignId, UUID kocId) {
            return findByCampaignIdAndKocId(campaignId, kocId).stream()
                    .mapToInt(ContentDraft::getVersion).max().orElse(0);
        }
        @Override public boolean existsSubmitted(UUID campaignId, UUID kocId) {
            return findByCampaignIdAndKocId(campaignId, kocId).stream()
                    .anyMatch(d -> d.getStatus() == DraftStatus.SUBMITTED);
        }
        @Override public boolean existsSubmittedByTaskId(UUID taskId) {
            return findByTaskId(taskId).stream().anyMatch(d -> d.getStatus() == DraftStatus.SUBMITTED);
        }
        @Override public boolean existsByPreviousDraftId(UUID previousDraftId) {
            return rows.values().stream().anyMatch(d -> previousDraftId.equals(d.getPreviousDraftId()));
        }
        @Override public List<ContentDraft> findByTaskId(UUID taskId) {
            return rows.values().stream().filter(d -> taskId.equals(d.getTaskId())).toList();
        }
    }

    private static final class FakeFeedbackRepo implements FeedbackRepositoryPort {
        final List<DraftFeedback> rows = new ArrayList<>();

        @Override public DraftFeedback save(DraftFeedback feedback) { rows.add(feedback); return feedback; }
        @Override public List<DraftFeedback> findByDraftId(UUID draftId) {
            return rows.stream().filter(f -> f.getDraftId().equals(draftId)).toList();
        }
    }

    private static final class FakeShipmentRepo implements ShipmentRepositoryPort {
        final Map<UUID, SampleShipment> rows = new HashMap<>();

        @Override public SampleShipment save(SampleShipment shipment) { rows.put(shipment.getId(), shipment); return shipment; }
        @Override public Optional<SampleShipment> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public List<SampleShipment> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(s -> campaignId.equals(s.getCampaignId())).toList();
        }
        @Override public List<SampleShipment> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(s -> businessId.equals(s.getBusinessId())).toList();
        }
        @Override public List<SampleShipment> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(s -> businessId.equals(s.getBusinessId())
                    && campaignId.equals(s.getCampaignId())).toList();
        }
        @Override public List<SampleShipment> findAll() { return new ArrayList<>(rows.values()); }
        @Override public List<SampleShipment> findByKocId(UUID kocId) {
            return rows.values().stream().filter(s -> kocId.equals(s.getKocId())).toList();
        }
        @Override public void deleteById(UUID id) { rows.remove(id); }
        @Override public boolean existsByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream().anyMatch(s -> campaignId.equals(s.getCampaignId())
                    && kocId.equals(s.getKocId()));
        }
        @Override public boolean existsDeliveredByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream().anyMatch(s -> campaignId.equals(s.getCampaignId())
                    && kocId.equals(s.getKocId()) && s.getStatus() == ShipmentStatus.DELIVERED);
        }
        @Override public Optional<SampleShipment> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream().filter(s -> campaignId.equals(s.getCampaignId())
                    && kocId.equals(s.getKocId())).findFirst();
        }
    }

    private static final class FakeKocResolve implements KocResolvePort {
        final UUID userId;
        UUID mappedKocId;

        FakeKocResolve(UUID userId, UUID kocId) {
            this.userId = userId;
            this.mappedKocId = kocId;
        }

        @Override public UUID resolveKocId(UUID userId) {
            if (!this.userId.equals(userId)) {
                throw new OperationNotPermittedException("Không phân giải được KOC từ userId");
            }
            return mappedKocId;
        }
    }

    private static final class FakeAgreementPort implements CampaignAgreementPort {
        @Override public com.influencer.content.core.domain.model.KocCampaignTerm saveTerm(com.influencer.content.core.domain.model.KocCampaignTerm term) { return term; }
        @Override public java.util.Optional<com.influencer.content.core.domain.model.KocCampaignTerm> findLatestTerm(UUID campaignId) { return java.util.Optional.empty(); }
        @Override public com.influencer.content.core.domain.model.KocAgreement saveAgreement(com.influencer.content.core.domain.model.KocAgreement agreement) { return agreement; }
        @Override public boolean existsJoined(UUID campaignId, UUID kocId) { return true; }
    }

    private static final class FakeAuditLog implements ContentAuditLogPort {
        final java.util.ArrayList<ContentAuditLog> logs = new java.util.ArrayList<>();
        @Override public void append(ContentAuditLog log) { logs.add(log); }
    }

/** Không dùng trong test hiện tại — mock đơn giản. */
    private static final class FakeFileUploadService implements FileUploadServicePort {
        FileUploadServicePort.UploadedFileInfo nextInfo = new UploadedFileInfo(
                UUID.randomUUID(), "https://cdn.example.com/task_image.jpg",
                "image.jpg", "image/jpeg", 102400, "TASK_SUBMISSION");

        @Override
        public UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId) {
            return nextInfo;
        }

        @Override
        public void retainDraftFile(UUID fileId, ContentDraft draft) {
        }

        @Override
        public UploadedFileInfo previewDraftFile(UUID fileId, ContentDraft draft) {
            return nextInfo;
        }

        @Override
        public Optional<UUID> legacyFileId(String mediaUrl) {
            return Optional.empty();
        }
    }
}
