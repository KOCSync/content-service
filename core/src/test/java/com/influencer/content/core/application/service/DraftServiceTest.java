package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.port.out.VirusScanPort;
import com.influencer.content.core.domain.exception.BadRequestException;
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
    private final FakeFileStoragePort fileStorage = new FakeFileStoragePort();
    private final FakeFileUploadService fileUploadService = new FakeFileUploadService();
    private final FakeVirusScan virusScan = new FakeVirusScan();
    private final FakeAuditLog auditLog = new FakeAuditLog();

    private ManageDraftUseCase service() {
        return new DraftService(drafts, feedbacks, shipments, kocResolve, agreements, campaignId -> BUSINESS_ID, fileStorage,
                fileUploadService, virusScan, auditLog);
    }

    /** Video mẫu có chữ ký MP4 hợp lệ (ftyp + major brand isom). */
    private static byte[] mp4() {
        byte[] data = new byte[24];
        data[4] = 'f';
        data[5] = 't';
        data[6] = 'y';
        data[7] = 'p';
        byte[] brand = "isom".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(brand, 0, data, 8, 4);
        return data;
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

        ContentDraft draft = service().submit(USER_ID,
                new ManageDraftUseCase.SubmitCommand(CAMPAIGN_ID, null,
                        mp4(), "draft.mp4", "video/mp4"));

        assertThat(draft.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(draft.getKocId()).isEqualTo(KOC_ID);
    }

    @Test
    void submitWithoutShipment_assignsVerifiedCampaignOwner() {
        ContentDraft draft = service().submit(USER_ID,
                new ManageDraftUseCase.SubmitCommand(CAMPAIGN_ID, null,
                        mp4(), "draft.mp4", "video/mp4"));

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

        assertThatThrownBy(() -> service().submit(USER_ID,
                new ManageDraftUseCase.SubmitCommand(CAMPAIGN_ID, null,
                        mp4(), "draft.mp4", "video/mp4")))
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

    @Test
    void submitThuong_khongTheNeLineageRevisionRequested() {
        ContentDraft previous = givenDraft(BUSINESS_ID, KOC_ID);
        service().review(BUSINESS_ID, USER_ID, previous.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.REVISION_REQUESTED, "sửa"));

        assertThatThrownBy(() -> service().submit(USER_ID,
                new ManageDraftUseCase.SubmitCommand(CAMPAIGN_ID, null,
                        mp4(), "draft.mp4", "video/mp4")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("resubmit");
    }

    // ===== video retention — R-GDPR =====

    @Test
    void uploadVideo_thayVideo_xoaFileCu() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        draft.storeVideo(draft.getId() + "/old.mp4", 100);
        drafts.save(draft);

        service().uploadVideo(USER_ID, draft.getId(), "new.mp4", "video/mp4", mp4());

        assertThat(fileStorage.deleted).containsExactly(draft.getId() + "/old.mp4");
        assertThat(drafts.rows.get(draft.getId()).getVideoFilePath()).isEqualTo(draft.getId() + "/new.mp4");
    }

    @Test
    void deleteVideo_kocChu_xoaFileVaClearDB() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        draft.storeVideo(draft.getId() + "/v.mp4", 200);
        drafts.save(draft);

        service().deleteVideo(USER_ID, draft.getId());

        ContentDraft after = drafts.rows.get(draft.getId());
        assertThat(after.hasVideo()).isFalse();
        assertThat(fileStorage.deleted).containsExactly(draft.getId() + "/v.mp4");
    }

    @Test
    void deleteVideo_draftAPPROVED_biChan409() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        draft.storeVideo(draft.getId() + "/v.mp4", 200);
        drafts.save(draft);
        service().review(BUSINESS_ID, USER_ID, draft.getId(),
                new ManageDraftUseCase.ReviewCommand(FeedbackDecision.APPROVED, "ok"));

        assertThatThrownBy(() -> service().deleteVideo(USER_ID, draft.getId()))
                .isInstanceOf(ConflictException.class);
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isTrue();
        assertThat(fileStorage.deleted).isEmpty();
    }

    @Test
    void deleteVideo_kocKhac_tra404() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        draft.storeVideo(draft.getId() + "/v.mp4", 200);
        drafts.save(draft);
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().deleteVideo(USER_ID, draft.getId()))
                .isInstanceOf(DraftNotFoundException.class);
        assertThat(fileStorage.deleted).isEmpty();
    }

    // ===== SEC-8 — file validation + virus scan =====

    @Test
    void uploadVideo_duoiMp4NhungMagicSai_biChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().uploadVideo(USER_ID, draft.getId(),
                "malware.mp4", "video/mp4", new byte[32]))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("ftyp");
        assertThat(fileStorage.lastSaved).isNull();
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isFalse();
    }

    @Test
    void uploadVideo_scanInfected_biChanKhongLuu() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        virusScan.result = new VirusScanPort.ScanResult(
                VirusScanPort.Status.INFECTED, "Eicar-Test-Signature");

        assertThatThrownBy(() -> service().uploadVideo(USER_ID, draft.getId(),
                "ok.mp4", "video/mp4", mp4()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Eicar-Test-Signature");
        assertThat(fileStorage.lastSaved).isNull();
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isFalse();
    }

    @Test
    void uploadVideo_scanTat_boQuaVanLuuDuoc() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        virusScan.result = VirusScanPort.ScanResult.SKIPPED;

        service().uploadVideo(USER_ID, draft.getId(), "ok.mp4", "video/mp4", mp4());

        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isTrue();
        assertThat(virusScan.scanned).isTrue();
    }

    @Test
    void uploadVideo_scanLoiKetNoi_boQuaVanLuuDuoc() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        virusScan.result = new VirusScanPort.ScanResult(VirusScanPort.Status.ERROR, "connection");

        service().uploadVideo(USER_ID, draft.getId(), "ok.mp4", "video/mp4", mp4());

        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isTrue();
    }

    // ===== presigned upload-url + complete (flow trực tiếp MinIO) =====

    @Test
    void presignVideo_kocChu_hopLe_capUrlVaObjectPath() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        var token = service().presignVideoUploadUrl(USER_ID, draft.getId(), "review.mp4");

        assertThat(token.uploadUrl()).startsWith("https://minio.local/presigned-put/");
        assertThat(token.objectPath()).startsWith(draft.getId() + "/");
        assertThat(token.objectPath()).endsWith(".mp4");
        assertThat(token.contentType()).isEqualTo("video/mp4");
        assertThat(token.maxBytes()).isEqualTo(200L * 1024 * 1024);
        assertThat(token.ttlSeconds()).isEqualTo(900);
    }

    @Test
    void presignVideo_fileKhongMp4_biChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().presignVideoUploadUrl(USER_ID, draft.getId(), "video.exe"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining(".mp4");
    }

    @Test
    void presignVideo_draftAPPROVED_biChan409() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        draft.applyDecision(FeedbackDecision.APPROVED);
        drafts.save(draft);

        assertThatThrownBy(() -> service().presignVideoUploadUrl(USER_ID, draft.getId(), "v.mp4"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("APPROVED");
    }

    @Test
    void presignVideo_kocKhac_tra404() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().presignVideoUploadUrl(USER_ID, draft.getId(), "v.mp4"))
                .isInstanceOf(DraftNotFoundException.class);
    }

    @Test
    void presignVideo_localStorage_biChanRangBuoc() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        fileStorage.presignSupported = false;

        assertThatThrownBy(() -> service().presignVideoUploadUrl(USER_ID, draft.getId(), "v.mp4"))
                .isInstanceOf(OperationNotPermittedException.class)
                .hasMessageContaining("STORAGE_TYPE=s3");
    }

    @Test
    void completeVideo_1MB_hopLe_capNhatVideoVaXoaFileCu() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        // Old video of the same draft already exists — the new upload must delete it
        String oldPath = "old/old.mp4";
        draft.storeVideo(oldPath, 123);
        drafts.save(draft);

        String objectPath = draft.getId() + "/ab12cd34-review.mp4";
        long size1Mb = 1024 * 1024;
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(size1Mb, "video/mp4"));
        fileStorage.openData.put(objectPath, mp4());
        virusScan.result = VirusScanPort.ScanResult.SKIPPED;

        service().completeVideoUpload(USER_ID, draft.getId(), objectPath);

        ContentDraft saved = drafts.rows.get(draft.getId());
        assertThat(saved.getVideoFilePath()).isEqualTo(objectPath);
        assertThat(saved.getVideoFileSize()).isEqualTo(size1Mb);
        assertThat(fileStorage.deleted).containsExactlyInAnyOrder(objectPath.isEmpty() ? "" : oldPath);
        assertThat(auditLog.logs).hasSize(1);
        assertThat(auditLog.logs.get(0).getEventType().name().contains("UPLOADED")).isTrue();
        assertThat(objectPath).contains("ab12cd34-");
    }

    @Test
    void completeVideo_201MB_vuotNguong_biXoaObjectVaChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        String objectPath = draft.getId() + "/aa11bb22-big.mp4";
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(201L * 1024 * 1024, "video/mp4"));
        fileStorage.openData.put(objectPath, mp4());

        assertThatThrownBy(() -> service().completeVideoUpload(USER_ID, draft.getId(), objectPath))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("200MB");

        assertThat(fileStorage.deleted).containsExactly(objectPath);
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isFalse();
    }

    @Test
    void completeVideo_50MB_hopLe() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        String objectPath = draft.getId() + "/cc55dd66-mid.mp4";
        long size50Mb = 50L * 1024 * 1024;
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(size50Mb, "video/mp4"));
        fileStorage.openData.put(objectPath, mp4());

        service().completeVideoUpload(USER_ID, draft.getId(), objectPath);

        assertThat(drafts.rows.get(draft.getId()).getVideoFileSize()).isEqualTo(size50Mb);
    }

    @Test
    void completeVideo_mimeKhongMp4_hiHatKhongLuu() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        String objectPath = draft.getId() + "/ee77ff88-weird.mp4";
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(1024, "application/octet-stream"));
        fileStorage.openData.put(objectPath, mp4());

        assertThatThrownBy(() -> service().completeVideoUpload(USER_ID, draft.getId(), objectPath))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("video/mp4");

        assertThat(fileStorage.deleted).containsExactly(objectPath);
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isFalse();
    }

    @Test
    void completeVideo_magicBytesKhongMp4_biXoaObject() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        String objectPath = draft.getId() + "/ff99aa00-fake.mp4";
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(1024, "video/mp4"));
        // exe có đuôi .mp4 — prefix bytes SZDD (không phải ftyp)
        byte[] exeBytes = { 'S','Z','D','D','x','e','x','e',' ','x','X','x' };
        fileStorage.openData.put(objectPath, exeBytes);

        assertThatThrownBy(() -> service().completeVideoUpload(USER_ID, draft.getId(), objectPath))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MP4");

        assertThat(fileStorage.deleted).containsExactly(objectPath);
    }

    @Test
    void completeVideo_virusInfected_biXoaObjectVaChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);
        String objectPath = draft.getId() + "/aa55cc77-virus.mp4";
        fileStorage.heads.put(objectPath,
                new FileStoragePort.StoredObjectInfo(1024, "video/mp4"));
        fileStorage.openData.put(objectPath, mp4());
        virusScan.result = new VirusScanPort.ScanResult(VirusScanPort.Status.INFECTED, "Win.Eicar");

        assertThatThrownBy(() -> service().completeVideoUpload(USER_ID, draft.getId(), objectPath))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("mã độc");

        assertThat(fileStorage.deleted).containsExactly(objectPath);
        assertThat(drafts.rows.get(draft.getId()).hasVideo()).isFalse();
    }

    @Test
    void completeVideo_chuaUpHoacHetHan_biChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().completeVideoUpload(
                USER_ID, draft.getId(), draft.getId() + "/bb44dd55-none.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("object");
    }

    @Test
    void completeVideo_objectPathKhacToken_biChan() {
        ContentDraft draft = givenDraft(BUSINESS_ID, KOC_ID);

        assertThatThrownBy(() -> service().completeVideoUpload(
                USER_ID, draft.getId(), "other/malicious.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("objectPath");

        assertThatThrownBy(() -> service().completeVideoUpload(
                USER_ID, draft.getId(), draft.getId() + "/../escape.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("objectPath");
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

    private static final class FakeFileStoragePort implements FileStoragePort {
        String lastSaved;
        final List<String> deleted = new ArrayList<>();
        // Cấu hình cho presigned flow tests
        java.util.Map<String, FileStoragePort.StoredObjectInfo> heads = new java.util.HashMap<>();
        java.util.Map<String, byte[]> openData = new java.util.HashMap<>();
        boolean presignSupported = true;

        @Override public String save(String path, java.io.InputStream data, long length) { lastSaved = path; return path; }
        @Override public String getSignedUrl(String path, java.time.Duration ttl) { return "https://minio.local/" + path; }
        @Override public void delete(String path) { deleted.add(path); }
        @Override public java.io.InputStream open(String path) {
            byte[] data = openData.getOrDefault(path, new byte[0]);
            return new java.io.ByteArrayInputStream(data);
        }
        @Override public String presignPutUrl(String path, java.time.Duration ttl, String contentType) {
            return presignSupported ? "https://minio.local/presigned-put/" + path : null;
        }
        @Override public FileStoragePort.StoredObjectInfo head(String path) {
            return heads.get(path);
        }
    }

    private static final class FakeVirusScan implements VirusScanPort {
        ScanResult result = ScanResult.SKIPPED;
        boolean scanned;

        @Override public ScanResult scan(byte[] data) {
            scanned = true;
            return result;
        }

        @Override public ScanResult scan(java.io.InputStream data) {
            scanned = true;
            return result;
        }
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
