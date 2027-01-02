package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.InventoryNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ProductInventory;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** FR-09 — CRUD tồn kho sản phẩm mẫu theo campaign (tenant BR-8.3). */
public class InventoryService implements ManageInventoryUseCase {

    private final InventoryRepositoryPort inventories;
    private final ContentAuditLogPort auditLog;
    private final CampaignOpenGuard campaignGuard;

    /** Chỉ dùng trong test: không kiểm trạng thái campaign. Bean chạy thật dùng constructor có guard. */
    public InventoryService(InventoryRepositoryPort inventories, ContentAuditLogPort auditLog) {
        this(inventories, auditLog, CampaignOpenGuard.UNCHECKED);
    }

    /** Campaign đã dừng / kết thúc: chặn thêm và sửa tồn kho mẫu (422). Xoá vẫn cho (dọn dữ liệu, không giữ chỗ). */
    public InventoryService(InventoryRepositoryPort inventories, ContentAuditLogPort auditLog,
                            CampaignOpenGuard campaignGuard) {
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.inventories = inventories;
        this.auditLog = auditLog;
    }

    @Override
    public ProductInventory create(UUID businessId, CreateCommand command) {
        if (command.campaignId() == null) {
            throw new com.influencer.content.core.domain.exception.BadRequestException(
                    "campaignId không được để trống");
        }
        if (command.totalQuantity() == null) {
            throw new com.influencer.content.core.domain.exception.BadRequestException(
                    "totalQuantity không được để trống");
        }
        campaignGuard.assertOpen(command.campaignId());
        String productName = command.productName() == null ? "" : command.productName().trim();
        inventories.findByCampaignIdAndProductName(command.campaignId(), productName)
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "Sản phẩm '" + productName + "' đã tồn tại trong tồn kho của chiến dịch này");
                });
        ProductInventory inventory = ProductInventory.create(
                command.campaignId(), businessId, productName, command.totalQuantity(), Instant.now());
        ProductInventory saved = inventories.save(inventory);
        auditLog.append(ContentAuditLog.append(businessId, null,
                ContentAuditLog.ENTITY_INVENTORY, saved.getId(),
                ContentAuditEventType.INVENTORY_CREATED, null, null, businessId,
                ContentAuditLog.json("productName", saved.getProductName(),
                        "quantity", saved.getTotalQuantity()),
                Instant.now()));
        return saved;
    }

    @Override
    public ProductInventory update(UUID businessId, UUID inventoryId, UpdateCommand command) {
        if (command.totalQuantity() == null) {
            throw new com.influencer.content.core.domain.exception.BadRequestException(
                    "totalQuantity không được để trống");
        }
        ProductInventory inventory = requireInventory(inventoryId);
        assertOwned(inventory, businessId);
        campaignGuard.assertOpen(inventory.getCampaignId());
        inventory.updateTotal(command.totalQuantity(), Instant.now());
        ProductInventory saved = inventories.save(inventory);
        auditLog.append(ContentAuditLog.append(businessId, null,
                ContentAuditLog.ENTITY_INVENTORY, saved.getId(),
                ContentAuditEventType.INVENTORY_UPDATED, null, null, businessId,
                ContentAuditLog.json("newQuantity", saved.getTotalQuantity()),
                Instant.now()));
        return saved;
    }

    @Override
    public void delete(UUID businessId, UUID inventoryId) {
        ProductInventory inventory = requireInventory(inventoryId);
        assertOwned(inventory, businessId);
        if (!inventory.isDeletable()) {
            throw new ConflictException(
                    "Còn " + inventory.getReservedQuantity() + " lô đang giữ chỗ — không thể xoá tồn kho");
        }
        inventories.deleteById(inventoryId);
        auditLog.append(ContentAuditLog.append(businessId, null,
                ContentAuditLog.ENTITY_INVENTORY, inventoryId,
                ContentAuditEventType.INVENTORY_DELETED, null, null, businessId,
                ContentAuditLog.json("productName", inventory.getProductName()),
                Instant.now()));
    }

    @Override
    public List<ProductInventory> list(UUID businessId, UUID campaignId) {
        // SEC-1 — BUSINESS loc theo tenant ngay o SQL; ADMIN (null) xem toan bo.
        List<ProductInventory> source;
        if (businessId == null) {
            source = campaignId == null ? inventories.findAll() : inventories.findByCampaignId(campaignId);
        } else {
            source = campaignId == null
                    ? inventories.findByBusinessId(businessId)
                    : inventories.findByBusinessIdAndCampaignId(businessId, campaignId);
        }
        return source.stream()
                .filter(inventory -> businessId == null || businessId.equals(inventory.getBusinessId()))
                .sorted(Comparator.comparing(ProductInventory::getCreatedAt).reversed())
                .toList();
    }

    private ProductInventory requireInventory(UUID inventoryId) {
        return inventories.findById(inventoryId)
                .orElseThrow(() -> new InventoryNotFoundException(
                        "Không tìm thấy tồn kho " + inventoryId));
    }

    /** businessId == null là ADMIN (không lọc tenant) — BR-8.3. */
    private void assertOwned(ProductInventory inventory, UUID businessId) {
        if (businessId == null) {
            return;
        }
        if (!businessId.equals(inventory.getBusinessId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu tồn kho này");
        }
    }
}
