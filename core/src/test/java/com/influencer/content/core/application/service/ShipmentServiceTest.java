package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.ProductInventory;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.SampleShipment;
import com.influencer.content.core.domain.model.ShipmentStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A5 — deliver tạo obligation; scheduler checkOverdue chuyển BREACHED. */
class ShipmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    private final FakeShipmentRepo shipments = new FakeShipmentRepo();
    private final FakeInventoryRepo inventories = new FakeInventoryRepo();
    private final FakeObligationRepo obligations = new FakeObligationRepo();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final FakeAgreementPort agreements = new FakeAgreementPort();
    private final FakeAuditLog auditLog = new FakeAuditLog();

    private ManageShipmentUseCase service() {
        return new ShipmentService(shipments, inventories, kocResolve, obligations, agreements,
                auditLog, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));
    }

    private SampleShipment givenShipped() {
        SampleShipment shipment = SampleShipment.create(CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                "Son moi", 1, 7, NOW);
        shipment.markShipped("VN123", NOW);
        shipments.save(shipment);
        return shipment;
    }

    private void givenInventory() {
        inventories.save(ProductInventory.create(CAMPAIGN_ID, BUSINESS_ID, "Son moi", 10, NOW));
    }

    @Test
    void deliver_taoObligationVoiDeadlineTheoDuration() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        SampleShipment result = service().deliver(USER_ID, false, shipment.getId());

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(result.getReceivedAt()).isEqualTo(NOW);

        assertThat(obligations.saved).hasSize(1);
        PublishingObligation obligation = obligations.saved.get(0);
        assertThat(obligation.getShipmentId()).isEqualTo(shipment.getId());
        assertThat(obligation.getCampaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(obligation.getKocId()).isEqualTo(KOC_ID);
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);
        assertThat(obligation.getDeadline()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(obligation.getRequiredPosts()).isEqualTo(1);
    }

    @Test
    void deliver_admin_khongCanKetQua() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        SampleShipment result = service().deliver(UUID.randomUUID(), true, shipment.getId());

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(obligations.saved).hasSize(1);
    }

    @Test
    void deliver_khongPhaiKocCuaMinh_throws() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        kocResolve.mappedKocId = UUID.randomUUID(); // KOC khac

        assertThatThrownBy(() -> service().deliver(USER_ID, false, shipment.getId()))
                .isInstanceOf(OperationNotPermittedException.class)
                .hasMessageContaining("không thuộc về KOC");
        assertThat(obligations.saved).isEmpty();
    }

    @Test
    void deliver_daDelivered_throws() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());

        assertThatThrownBy(() -> service().deliver(USER_ID, false, shipment.getId()))
                .isInstanceOf(ConflictException.class);
        assertThat(obligations.saved).hasSize(1); // khong tao obligation lan 2
    }

    @Test
    void create_macDinhRequiredPosts1Duration7() {
        givenInventory();

        SampleShipment result = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        assertThat(result.getRequiredPosts()).isEqualTo(1);
        assertThat(result.getCampaignDurationDays()).isEqualTo(7);
    }

    @Test
    void create_truyenRequiredPostsDuration_custom() {
        givenInventory();

        SampleShipment result = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi", 3, 14));

        assertThat(result.getRequiredPosts()).isEqualTo(3);
        assertThat(result.getCampaignDurationDays()).isEqualTo(14);
    }

    @Test
    void create_khaiBaoProductUrl_luuVaoShipment() {
        givenInventory();

        SampleShipment result = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi",
                        null, null, "https://shop.tiktok.com/view/product/123"));

        assertThat(result.getProductUrl()).isEqualTo("https://shop.tiktok.com/view/product/123");
    }

    @Test
    void create_khongTruyenProductUrl_null() {
        givenInventory();

        SampleShipment result = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        assertThat(result.getProductUrl()).isNull();
    }

    @Test
    void ship_trackingNo_roundTripVaAudit() {
        givenInventory();
        SampleShipment pending = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        SampleShipment result = service().ship(BUSINESS_ID, pending.getId(), " VN789 ");

        assertThat(result.getTrackingNo()).isEqualTo("VN789");
        assertThat(shipments.findById(pending.getId()).orElseThrow().getTrackingNo()).isEqualTo("VN789");
        assertThat(auditLog.logs.get(auditLog.logs.size() - 1).getPayloadSummary())
                .contains("VN789");
    }

    @Test
    void checkOverdue_quaHanVanOpen_chuyenBreachedVaLuu() {
        PublishingObligation open = PublishingObligation.create(
                UUID.randomUUID(), CAMPAIGN_ID, KOC_ID, 1, 1, NOW);
        obligations.save(open);

        int breached = service().checkOverdue(NOW.plus(Duration.ofDays(2)));

        assertThat(breached).isEqualTo(1);
        assertThat(open.getStatus()).isEqualTo(ObligationStatus.BREACHED);
        assertThat(obligations.saved).hasSize(1);
    }

    @Test
    void checkOverdue_chuaQuaHan_khongDoi() {
        PublishingObligation open = PublishingObligation.create(
                UUID.randomUUID(), CAMPAIGN_ID, KOC_ID, 1, 7, NOW);
        obligations.save(open);

        int breached = service().checkOverdue(NOW.plus(Duration.ofDays(6)));

        assertThat(breached).isZero();
        assertThat(open.getStatus()).isEqualTo(ObligationStatus.OPEN);
    }

    @Test
    void checkOverdue_daFulfilled_khongChamVao() {
        PublishingObligation done = PublishingObligation.create(
                UUID.randomUUID(), CAMPAIGN_ID, KOC_ID, 1, 1, NOW);
        done.confirmPost(NOW.plus(Duration.ofHours(1)));
        obligations.save(done);

        int breached = service().checkOverdue(NOW.plus(Duration.ofDays(30)));

        assertThat(breached).isZero();
        assertThat(done.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void listMine_resolveKocId_locTheoChu() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());

        List<PublishingObligation> mine = service().listMine(USER_ID);

        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).getKocId()).isEqualTo(KOC_ID);
    }

    @Test
    void getObligation_kocChu_pass() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());
        UUID obligationId = obligations.saved.get(0).getId();

        PublishingObligation result = service().getObligation(USER_ID, true, null, obligationId);

        assertThat(result.getId()).isEqualTo(obligationId);
    }

    @Test
    void getObligation_kocKhac_throws() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());
        UUID obligationId = obligations.saved.get(0).getId();
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().getObligation(USER_ID, true, null, obligationId))
                .isInstanceOf(com.influencer.content.core.domain.exception.ShipmentNotFoundException.class);
    }

    @Test
    void getObligation_businessChuDung_pass() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());
        UUID obligationId = obligations.saved.get(0).getId();

        PublishingObligation result = service().getObligation(
                UUID.randomUUID(), false, BUSINESS_ID, obligationId);

        assertThat(result.getId()).isEqualTo(obligationId);
    }

    @Test
    void getObligation_businessKhac_throws() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());
        UUID obligationId = obligations.saved.get(0).getId();

        assertThatThrownBy(() -> service().getObligation(
                UUID.randomUUID(), false, UUID.randomUUID(), obligationId))
                .isInstanceOf(com.influencer.content.core.domain.exception.ShipmentNotFoundException.class);
    }

    // ===== SEC-1 — ngan truy cap cheo doanh nghiep =====

    @Test
    void list_businessKhac_khongThayShipment() {
        givenInventory();
        givenShipped();

        List<SampleShipment> result = service().list(UUID.randomUUID(), null);

        assertThat(result).isEmpty();
    }

    @Test
    void list_businessChu_thayShipment() {
        givenInventory();
        givenShipped();

        assertThat(service().list(BUSINESS_ID, null)).hasSize(1);
    }

    @Test
    void list_admin_khongLocThayTatCa() {
        givenInventory();
        givenShipped();

        assertThat(service().list(null, null)).hasSize(1);
    }

    @Test
    void getById_businessKhac_tra404() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        assertThatThrownBy(() -> service().getById(UUID.randomUUID(), shipment.getId()))
                .isInstanceOf(com.influencer.content.core.domain.exception.ShipmentNotFoundException.class);
    }

    @Test
    void ship_businessKhac_tra403() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        assertThatThrownBy(() -> service().ship(UUID.randomUUID(), shipment.getId(), "VN1"))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void cancel_businessKhac_tra403() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        assertThatThrownBy(() -> service().cancel(UUID.randomUUID(), shipment.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(shipments.rows).containsKey(shipment.getId());
    }

    @Test
    void create_tonKhoCuaDoanhNghiepKhac_tra403() {
        givenInventory();

        assertThatThrownBy(() -> service().create(UUID.randomUUID(),
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi")))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void deliver_kocKhacDaCo_thu2_throws() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        service().deliver(USER_ID, false, shipment.getId());
        int obligationsBefore = obligations.saved.size();

        // KOC khac goi lai deliver tren cung shipment
        UUID otherUserId = UUID.randomUUID();
        FakeKocResolve otherResolve = new FakeKocResolve(otherUserId, UUID.randomUUID());
        ManageShipmentUseCase otherService = new ShipmentService(shipments, inventories,
                otherResolve, obligations, agreements, auditLog, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));

        assertThatThrownBy(() -> otherService.deliver(otherUserId, false, shipment.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(obligations.saved).hasSize(obligationsBefore);
    }

    // ===== campaign đã dừng / kết thúc =====

    private ManageShipmentUseCase guarded(String campaignStatus) {
        return new ShipmentService(shipments, inventories, kocResolve, obligations, agreements, auditLog,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), new CampaignOpenGuard(id -> campaignStatus));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void create_campaignDaDung_422_khongGiuChoTonKho(String status) {
        givenInventory();

        assertThatThrownBy(() -> guarded(status).create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi")))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(shipments.findByCampaignId(CAMPAIGN_ID)).isEmpty();
        assertThat(inventories.findByCampaignIdAndProductName(CAMPAIGN_ID, "Son moi").orElseThrow()
                .getReservedQuantity()).isZero();
    }

    @Test
    void create_campaignDangChay_choTao() {
        givenInventory();

        SampleShipment result = guarded("ACTIVE").create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.PENDING);
    }

    @Test
    void ship_campaignDaDung_422_vanPending() {
        givenInventory();
        SampleShipment pending = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        assertThatThrownBy(() -> guarded("CANCELLED").ship(BUSINESS_ID, pending.getId(), "VN1"))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(shipments.findById(pending.getId()).orElseThrow().getStatus()).isEqualTo(ShipmentStatus.PENDING);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void deliver_campaignDaDung_vanNhanHang_khongMoNghiaVuDangBai(String status) {
        givenInventory();
        SampleShipment shipment = givenShipped();

        SampleShipment result = guarded(status).deliver(USER_ID, false, shipment.getId());

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(result.getReceivedAt()).isEqualTo(NOW);
        assertThat(obligations.saved).isEmpty();
    }

    @Test
    void deliver_campaignDangChay_vanMoNghiaVu() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        guarded("ACTIVE").deliver(USER_ID, false, shipment.getId());

        assertThat(obligations.saved).hasSize(1);
    }

    @Test
    void deliver_khongDocDuocTrangThai_503_vanShipped() {
        givenInventory();
        SampleShipment shipment = givenShipped();

        assertThatThrownBy(() -> guarded(null).deliver(USER_ID, false, shipment.getId()))
                .isInstanceOf(com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException.class);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.SHIPPED);
        assertThat(obligations.saved).isEmpty();
    }

    @Test
    void deliver_khongPhaiKocCuaMinh_van403TruocKhiHoiCampaign() {
        givenInventory();
        SampleShipment shipment = givenShipped();
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> guarded("CANCELLED").deliver(USER_ID, false, shipment.getId()))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void cancel_campaignDaDung_vanChoHuyVaTraChoTonKho() {
        givenInventory();
        SampleShipment pending = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        guarded("CANCELLED").cancel(BUSINESS_ID, pending.getId());

        assertThat(shipments.findById(pending.getId())).isEmpty();
        assertThat(inventories.findByCampaignIdAndProductName(CAMPAIGN_ID, "Son moi").orElseThrow()
                .getReservedQuantity()).isZero();
    }

    @Test
    void ship_khongDocDuocTrangThaiCampaign_503() {
        givenInventory();
        SampleShipment pending = service().create(BUSINESS_ID,
                new ManageShipmentUseCase.CreateCommand(CAMPAIGN_ID, KOC_ID, "Son moi"));

        assertThatThrownBy(() -> guarded(null).ship(BUSINESS_ID, pending.getId(), "VN1"))
                .isInstanceOf(com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException.class);
    }

    // ===== fakes =====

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
            return rows.values().stream().anyMatch(s -> campaignId.equals(s.getCampaignId()) && kocId.equals(s.getKocId()));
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

    private static final class FakeInventoryRepo implements InventoryRepositoryPort {
        final Map<UUID, ProductInventory> rows = new HashMap<>();

        @Override public ProductInventory save(ProductInventory inventory) { rows.put(inventory.getId(), inventory); return inventory; }
        @Override public Optional<ProductInventory> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public Optional<ProductInventory> findByCampaignIdAndProductName(UUID campaignId, String productName) {
            return rows.values().stream().filter(i -> campaignId.equals(i.getCampaignId())
                    && productName.equals(i.getProductName())).findFirst();
        }
        @Override public List<ProductInventory> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(i -> campaignId.equals(i.getCampaignId())).toList();
        }
        @Override public List<ProductInventory> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(i -> businessId.equals(i.getBusinessId())).toList();
        }
        @Override public List<ProductInventory> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(i -> businessId.equals(i.getBusinessId())
                    && campaignId.equals(i.getCampaignId())).toList();
        }
        @Override public List<ProductInventory> findAll() { return new ArrayList<>(rows.values()); }
        @Override public void deleteById(UUID id) { rows.remove(id); }
    }

    private static final class FakeObligationRepo implements ObligationRepositoryPort {
        final List<PublishingObligation> saved = new ArrayList<>();

        @Override public PublishingObligation save(PublishingObligation obligation) { saved.removeIf(o -> o.getId().equals(obligation.getId())); saved.add(obligation); return obligation; }
        @Override public Optional<PublishingObligation> findById(UUID id) {
            return saved.stream().filter(o -> o.getId().equals(id)).findFirst();
        }
        @Override public Optional<PublishingObligation> findByShipmentId(UUID shipmentId) {
            return saved.stream().filter(o -> o.getShipmentId().equals(shipmentId)).findFirst();
        }
        @Override public Optional<PublishingObligation> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return saved.stream().filter(o -> o.getCampaignId().equals(campaignId)
                    && o.getKocId().equals(kocId)).findFirst();
        }
        @Override public List<PublishingObligation> findByCampaignId(UUID campaignId) {
            return saved.stream().filter(o -> o.getCampaignId().equals(campaignId)).toList();
        }
        @Override public List<PublishingObligation> findByKocId(UUID kocId) {
            return saved.stream().filter(o -> o.getKocId().equals(kocId)).toList();
        }
        @Override public List<PublishingObligation> findOverdue(Instant now) {
            return saved.stream().filter(o -> o.getStatus() == ObligationStatus.OPEN
                    && o.getDeadline().isBefore(now)).toList();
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
}
