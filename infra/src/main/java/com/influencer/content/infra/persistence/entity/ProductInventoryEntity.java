package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ProductInventory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * JPA entity khớp bảng {@code product_inventories} (FR-09 — Liquibase tạo).
 * Timestamp = timestamp without time zone nên dùng LocalDateTime.
 */
@Entity
@Table(name = "product_inventories",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_product_inventories_campaign_product",
                columnNames = {"campaign_id", "product_name"}))
public class ProductInventoryEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "business_id")
    private UUID businessId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "total_quantity", nullable = false)
    private Integer totalQuantity;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity;

    @Column(name = "shipped_quantity", nullable = false)
    private Integer shippedQuantity;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ProductInventoryEntity() {
    }

    public static ProductInventoryEntity from(ProductInventory inventory) {
        ProductInventoryEntity entity = new ProductInventoryEntity();
        entity.id = inventory.getId();
        entity.campaignId = inventory.getCampaignId();
        entity.businessId = inventory.getBusinessId();
        entity.productName = inventory.getProductName();
        entity.totalQuantity = inventory.getTotalQuantity();
        entity.reservedQuantity = inventory.getReservedQuantity();
        entity.shippedQuantity = inventory.getShippedQuantity();
        entity.createdAt = toLocal(inventory.getCreatedAt());
        entity.updatedAt = toLocal(inventory.getUpdatedAt());
        return entity;
    }

    /** Cập nhật entity đã nạp từ DB (giữ nguyên id/createdAt). */
    public void apply(ProductInventory inventory) {
        this.totalQuantity = inventory.getTotalQuantity();
        this.reservedQuantity = inventory.getReservedQuantity();
        this.shippedQuantity = inventory.getShippedQuantity();
        this.updatedAt = toLocal(inventory.getUpdatedAt());
    }

    public ProductInventory toDomain() {
        return ProductInventory.restore(id, campaignId, businessId, productName,
                totalQuantity, reservedQuantity, shippedQuantity,
                createdAt.toInstant(ZoneOffset.UTC), updatedAt.toInstant(ZoneOffset.UTC));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }
}
