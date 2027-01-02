package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.InventoryNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.ShipmentNotFoundException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ProductInventory;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.SampleShipment;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * FR-09 — Vận chuyển sản phẩm mẫu: tạo yêu cầu (giữ chỗ tồn kho),
 * đánh dấu đã gửi, huỷ, KOC xác nhận nhận hàng (FR-10).
 *
 * <p>Ship/cancel cập nhật cả shipment và inventory — adapter lưu từng bản
 * ghi trong transaction riêng (kho demo, chấp nhận được).</p>
 */
public class ShipmentService implements ManageShipmentUseCase {

    private final ShipmentRepositoryPort shipments;
    private final InventoryRepositoryPort inventories;
    private final KocResolvePort kocResolve;
    private final com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations;
    private final CampaignAgreementPort agreements;
    private final ContentAuditLogPort auditLog;
    private final java.time.Clock clock;
    private final CampaignOpenGuard campaignGuard;

    /** Chỉ dùng trong test: không kiểm trạng thái campaign. Bean chạy thật dùng constructor có guard. */
    public ShipmentService(ShipmentRepositoryPort shipments,
                           InventoryRepositoryPort inventories,
                           KocResolvePort kocResolve,
                           com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                           CampaignAgreementPort agreements,
                           ContentAuditLogPort auditLog,
                           java.time.Clock clock) {
        this(shipments, inventories, kocResolve, obligations, agreements, auditLog, clock,
                CampaignOpenGuard.UNCHECKED);
    }

    /**
     * Campaign đã dừng / kết thúc: chặn tạo và gửi hàng mẫu (422). KOC vẫn xác nhận nhận hàng đã gửi nhưng không mở
     * nghĩa vụ đăng bài. Huỷ yêu cầu còn PENDING vẫn cho — chỉ trả lại chỗ giữ tồn kho.
     */
    public ShipmentService(ShipmentRepositoryPort shipments,
                           InventoryRepositoryPort inventories,
                           KocResolvePort kocResolve,
                           com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                           CampaignAgreementPort agreements,
                           ContentAuditLogPort auditLog,
                           java.time.Clock clock,
                           CampaignOpenGuard campaignGuard) {
        this.shipments = shipments;
        this.inventories = inventories;
        this.kocResolve = kocResolve;
        this.obligations = obligations;
        this.agreements = agreements;
        this.auditLog = auditLog;
        this.clock = clock;
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
    }

    @Override
    public SampleShipment create(UUID businessId, CreateCommand command) {
        if (command.campaignId() == null) {
            throw new BadRequestException("campaignId không được để trống");
        }
        String productName = command.productName() == null ? "" : command.productName().trim();
        ProductInventory inventory = inventories
                .findByCampaignIdAndProductName(command.campaignId(), productName)
                .orElseThrow(() -> new InventoryNotFoundException(
                        "Chưa có tồn kho sản phẩm '" + productName + "' cho chiến dịch này"));
        assertOwned(inventory, businessId);
        campaignGuard.assertOpen(command.campaignId());

        // BIZ-12 — KOC phải joined campaign trước khi nhận hàng.
        if (!agreements.existsJoined(command.campaignId(), command.kocId())) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể tạo shipment");
        }

        int requiredPosts = command.requiredPosts() == null ? 1 : command.requiredPosts();
        int durationDays = command.campaignDurationDays() == null ? 7 : command.campaignDurationDays();

        Instant now = clock.instant();
        inventory.reserve(now);
        SampleShipment shipment = SampleShipment.create(
                command.campaignId(), businessId, command.kocId(), productName,
                command.productUrl(), requiredPosts, durationDays, now);
        inventories.save(inventory);
        SampleShipment saved = shipments.save(shipment);
        auditLog.append(ContentAuditLog.append(businessId, command.kocId(),
                ContentAuditLog.ENTITY_SHIPMENT, saved.getId(),
                ContentAuditEventType.SHIPMENT_CREATED, null, saved.getStatus().name(),
                businessId,
                ContentAuditLog.json("productName", saved.getProductName(),
                        "campaignId", saved.getCampaignId()),
                now));
        return saved;
    }

    @Override
    public SampleShipment ship(UUID businessId, UUID shipmentId, String trackingNo) {
        SampleShipment shipment = requireShipment(shipmentId);
        assertOwned(shipment, businessId);
        campaignGuard.assertOpen(shipment.getCampaignId());
        ProductInventory inventory = requireInventoryOf(shipment);

        Instant now = clock.instant();
        inventory.markShipped(now);
        shipment.markShipped(trackingNo, now);
        inventories.save(inventory);
        SampleShipment saved = shipments.save(shipment);
        auditLog.append(ContentAuditLog.append(businessId, saved.getKocId(),
                ContentAuditLog.ENTITY_SHIPMENT, saved.getId(),
                ContentAuditEventType.SHIPMENT_SHIPPED,
                com.influencer.content.core.domain.model.ShipmentStatus.PENDING.name(),
                com.influencer.content.core.domain.model.ShipmentStatus.SHIPPED.name(),
                businessId,
                ContentAuditLog.json("trackingNo", saved.getTrackingNo()),
                now));
        return saved;
    }

    @Override
    public void cancel(UUID businessId, UUID shipmentId) {
        SampleShipment shipment = requireShipment(shipmentId);
        assertOwned(shipment, businessId);
        if (shipment.getStatus() != com.influencer.content.core.domain.model.ShipmentStatus.PENDING) {
            throw new ConflictException(
                    "Chỉ huỷ được yêu cầu còn PENDING (hiện tại: " + shipment.getStatus() + ")");
        }
        ProductInventory inventory = requireInventoryOf(shipment);
        inventory.releaseReserved(clock.instant());
        inventories.save(inventory);
        // ERD enum shipment_status không có cancelled — huỷ = xoá bản ghi pending.
        shipments.deleteById(shipmentId);
        auditLog.append(ContentAuditLog.append(businessId, shipment.getKocId(),
                ContentAuditLog.ENTITY_SHIPMENT, shipmentId,
                ContentAuditEventType.SHIPMENT_CANCELLED,
                com.influencer.content.core.domain.model.ShipmentStatus.PENDING.name(), null,
                businessId,
                ContentAuditLog.json("reason", "BUSINESS_CANCELLED"),
                clock.instant()));
    }

    @Override
    public SampleShipment deliver(UUID callerUserId, boolean isAdmin, UUID shipmentId) {
        SampleShipment shipment = requireShipment(shipmentId);
        if (!isAdmin) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (!kocId.equals(shipment.getKocId())) {
                throw new OperationNotPermittedException(
                        "Lô hàng này không thuộc về KOC đang đăng nhập");
            }
        }
        // Hàng đã gửi trước khi campaign dừng / kết thúc: KOC vẫn xác nhận nhận được (không kẹt SHIPPED), nhưng không
        // mở nghĩa vụ đăng bài mới. Không đọc được trạng thái campaign → 503 (không đoán).
        boolean campaignOpen = isCampaignOpen(shipment.getCampaignId());
        Instant now = clock.instant();
        shipment.markDelivered(now);
        SampleShipment saved = shipments.save(shipment);
        // A5 — mở nghĩa vụ đăng bài tính từ lúc nhận hàng.
        // Migration 026: UNIQUE (campaign, koc) — nếu obligation đã tồn tại (từ confirm-terms,
        // campaign không mẫu), rebase deadline về receivedAt + days (quy tắc nhóm: có mẫu).
        if (campaignOpen && obligations.findByShipmentId(shipment.getId()).isEmpty()) {
            obligations.findByCampaignIdAndKocId(shipment.getCampaignId(), shipment.getKocId())
                    .ifPresentOrElse(
                            existing -> {
                                if (existing.attachShipment(shipment.getId(), shipment.getRequiredPosts(),
                                        shipment.getCampaignDurationDays(), saved.getReceivedAt(), now)) {
                                    obligations.save(existing);
                                }
                            },
                            () -> obligations.save(PublishingObligation.create(
                                    shipment.getId(), shipment.getCampaignId(), shipment.getKocId(),
                                    shipment.getBusinessId(), shipment.getRequiredPosts(),
                                    shipment.getCampaignDurationDays(), saved.getReceivedAt())));
        }
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_SHIPMENT, saved.getId(),
                ContentAuditEventType.SHIPMENT_DELIVERED,
                com.influencer.content.core.domain.model.ShipmentStatus.SHIPPED.name(),
                com.influencer.content.core.domain.model.ShipmentStatus.DELIVERED.name(),
                callerUserId,
                null, now));
        return saved;
    }

    private boolean isCampaignOpen(java.util.UUID campaignId) {
        try {
            campaignGuard.assertOpen(campaignId);
            return true;
        } catch (com.influencer.content.core.domain.exception.CampaignClosedException closed) {
            return false;
        }
    }

    @Override
    public int checkOverdue(Instant now) {
        Instant nowRef = now == null ? clock.instant() : now;
        int breached = 0;
        for (com.influencer.content.core.domain.model.PublishingObligation obligation
                : obligations.findOverdue(nowRef)) {
            if (obligation.markBreached(nowRef)) {
                obligations.save(obligation);
                auditLog.append(ContentAuditLog.append(null, obligation.getKocId(),
                        ContentAuditLog.ENTITY_OBLIGATION, obligation.getId(),
                        ContentAuditEventType.OBLIGATION_BREACHED,
                        com.influencer.content.core.domain.model.ObligationStatus.OPEN.name(),
                        com.influencer.content.core.domain.model.ObligationStatus.BREACHED.name(),
                        null,
                        ContentAuditLog.json("campaignId", obligation.getCampaignId()),
                        nowRef));
                breached++;
            }
        }
        return breached;
    }

    @Override
    public java.util.List<com.influencer.content.core.domain.model.PublishingObligation> listMine(
            UUID callerUserId) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        return obligations.findByKocId(kocId);
    }

    @Override
    public com.influencer.content.core.domain.model.PublishingObligation getObligation(
            UUID callerUserId, boolean isKoc, UUID businessId, UUID obligationId) {
        com.influencer.content.core.domain.model.PublishingObligation obligation = obligations
                .findById(obligationId)
                .orElseThrow(() -> new ShipmentNotFoundException(
                        "Không tìm thấy nghĩa vụ đăng bài " + obligationId));
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (!kocId.equals(obligation.getKocId())) {
                throw new ShipmentNotFoundException(
                        "Không tìm thấy nghĩa vụ đăng bài " + obligationId);
            }
            return obligation;
        }
        SampleShipment shipment = requireShipment(obligation.getShipmentId());
        if (businessId != null && !businessId.equals(shipment.getBusinessId())) {
            throw new ShipmentNotFoundException(
                    "Không tìm thấy nghĩa vụ đăng bài " + obligationId);
        }
        return obligation;
    }

    @Override
    public List<SampleShipment> list(UUID businessId, UUID campaignId) {
        // SEC-1 — BUSINESS loc theo tenant ngay o SQL; ADMIN (null) xem toan bo.
        List<SampleShipment> source;
        if (businessId == null) {
            source = campaignId == null ? shipments.findAll() : shipments.findByCampaignId(campaignId);
        } else {
            source = campaignId == null
                    ? shipments.findByBusinessId(businessId)
                    : shipments.findByBusinessIdAndCampaignId(businessId, campaignId);
        }
        return source.stream()
                .filter(shipment -> businessId == null || businessId.equals(shipment.getBusinessId()))
                .sorted(Comparator.comparing(SampleShipment::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public List<SampleShipment> listMineShipments(UUID callerUserId) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        return shipments.findByKocId(kocId).stream()
                .sorted(Comparator.comparing(SampleShipment::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public SampleShipment getById(UUID businessId, UUID shipmentId) {
        SampleShipment shipment = requireShipment(shipmentId);
        if (businessId != null && !businessId.equals(shipment.getBusinessId())) {
            throw new ShipmentNotFoundException("Không tìm thấy yêu cầu vận chuyển " + shipmentId);
        }
        return shipment;
    }

    private SampleShipment requireShipment(UUID shipmentId) {
        return shipments.findById(shipmentId)
                .orElseThrow(() -> new ShipmentNotFoundException(
                        "Không tìm thấy yêu cầu vận chuyển " + shipmentId));
    }

    private ProductInventory requireInventoryOf(SampleShipment shipment) {
        return inventories
                .findByCampaignIdAndProductName(shipment.getCampaignId(), shipment.getProductName())
                .orElseThrow(() -> new InventoryNotFoundException(
                        "Tồn kho của sản phẩm '" + shipment.getProductName() + "' không còn"));
    }

    private void assertOwned(ProductInventory inventory, UUID businessId) {
        if (businessId == null) {
            return;
        }
        if (!businessId.equals(inventory.getBusinessId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu tồn kho này");
        }
    }

    private void assertOwned(SampleShipment shipment, UUID businessId) {
        if (businessId == null) {
            return;
        }
        if (!businessId.equals(shipment.getBusinessId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu yêu cầu vận chuyển này");
        }
    }
}
