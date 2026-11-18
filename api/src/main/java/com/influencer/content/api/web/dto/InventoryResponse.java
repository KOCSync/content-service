package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.ProductInventory;

import java.time.Instant;
import java.util.UUID;

/** Response tồn kho — kèm availableQuantity tính sẵn cho UI. */
public record InventoryResponse(
        UUID id,
        UUID campaignId,
        String productName,
        int totalQuantity,
        int reservedQuantity,
        int shippedQuantity,
        int availableQuantity,
        Instant createdAt,
        Instant updatedAt) {

    public static InventoryResponse from(ProductInventory inventory) {
        return new InventoryResponse(
                inventory.getId(),
                inventory.getCampaignId(),
                inventory.getProductName(),
                inventory.getTotalQuantity(),
                inventory.getReservedQuantity(),
                inventory.getShippedQuantity(),
                inventory.availableQuantity(),
                inventory.getCreatedAt(),
                inventory.getUpdatedAt());
    }
}
