package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;

import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code product_inventories} (FR-09): tồn kho sản phẩm mẫu theo campaign.
 *
 * <p>Invariant: {@code total_quantity >= reserved_quantity + shipped_quantity} —
 * luôn giữ khi update/reserve/ship. {@code available = total - reserved - shipped}.</p>
 *
 * <p>{@code businessId} là bổ sung so với ERD (BR-8.3 — khóa cô lập tenant;
 * ERD ghi business_id nằm ở campaigns nhưng campaign-service chưa có).</p>
 */
public final class ProductInventory {

    private final UUID id;
    private final UUID campaignId;
    private final UUID businessId;
    private final String productName;
    private int totalQuantity;
    private int reservedQuantity;
    private int shippedQuantity;
    private final Instant createdAt;
    private Instant updatedAt;

    private ProductInventory(UUID id, UUID campaignId, UUID businessId, String productName,
                             int totalQuantity, int reservedQuantity, int shippedQuantity,
                             Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.campaignId = campaignId;
        this.businessId = businessId;
        this.productName = productName;
        this.totalQuantity = totalQuantity;
        this.reservedQuantity = reservedQuantity;
        this.shippedQuantity = shippedQuantity;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static ProductInventory create(UUID campaignId, UUID businessId, String productName,
                                          int totalQuantity, Instant now) {
        String name = productName == null ? null : productName.trim();
        if (name == null || name.isBlank()) {
            throw new BadRequestException("productName không được để trống");
        }
        if (totalQuantity < 0) {
            throw new BadRequestException("totalQuantity phải >= 0");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new ProductInventory(UUID.randomUUID(), campaignId, businessId, name,
                totalQuantity, 0, 0, nowRef, nowRef);
    }

    /** Khôi phục từ persistence (giữ nguyên id/createdAt/counters). */
    public static ProductInventory restore(UUID id, UUID campaignId, UUID businessId, String productName,
                                           int totalQuantity, int reservedQuantity, int shippedQuantity,
                                           Instant createdAt, Instant updatedAt) {
        return new ProductInventory(id, campaignId, businessId, productName,
                totalQuantity, reservedQuantity, shippedQuantity, createdAt, updatedAt);
    }

    /** FR-09 — cập nhật tổng số (không được nhỏ hơn reserved + shipped). */
    public void updateTotal(int newTotal, Instant now) {
        if (newTotal < 0) {
            throw new BadRequestException("totalQuantity phải >= 0");
        }
        if (newTotal < reservedQuantity + shippedQuantity) {
            throw new ConflictException(
                    "totalQuantity mới (" + newTotal + ") nhỏ hơn reserved + shipped ("
                            + (reservedQuantity + shippedQuantity) + ")");
        }
        this.totalQuantity = newTotal;
        this.updatedAt = now;
    }

    /** Giữ chỗ 1 đơn vị khi tạo sample_shipment (pending). */
    public void reserve(Instant now) {
        if (availableQuantity() < 1) {
            throw new ConflictException(
                    "Tồn kho không đủ để giữ chỗ (available=" + availableQuantity() + ")");
        }
        this.reservedQuantity++;
        this.updatedAt = now;
    }

    /** Trả lại chỗ khi huỷ shipment pending. */
    public void releaseReserved(Instant now) {
        if (reservedQuantity < 1) {
            throw new ConflictException("Không có chỗ nào để trả lại");
        }
        this.reservedQuantity--;
        this.updatedAt = now;
    }

    /** Ship: reserved -1, shipped +1 (đã thực gửi — theo dõi tồn kho theo campaign). */
    public void markShipped(Instant now) {
        if (reservedQuantity < 1) {
            throw new ConflictException("Không có lô hàng nào đang giữ chỗ");
        }
        this.reservedQuantity--;
        this.shippedQuantity++;
        this.updatedAt = now;
    }

    /** Chỉ cho xoá khi không còn lô đang giữ chỗ. */
    public boolean isDeletable() {
        return reservedQuantity == 0;
    }

    public int availableQuantity() {
        return totalQuantity - reservedQuantity - shippedQuantity;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getBusinessId() {
        return businessId;
    }

    public String getProductName() {
        return productName;
    }

    public int getTotalQuantity() {
        return totalQuantity;
    }

    public int getReservedQuantity() {
        return reservedQuantity;
    }

    public int getShippedQuantity() {
        return shippedQuantity;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
