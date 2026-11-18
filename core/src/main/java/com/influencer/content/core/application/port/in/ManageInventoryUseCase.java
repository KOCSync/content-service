package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ProductInventory;

import java.util.List;
import java.util.UUID;

/**
 * FR-09 — Tạo / cập nhật / xoá tồn kho sản phẩm mẫu theo chiến dịch.
 * {@code businessId} = null nghĩa là caller ADMIN (không lọc tenant).
 */
public interface ManageInventoryUseCase {

    record CreateCommand(UUID campaignId, String productName, Integer totalQuantity) {
    }

    record UpdateCommand(Integer totalQuantity) {
    }

    ProductInventory create(UUID businessId, CreateCommand command);

    ProductInventory update(UUID businessId, UUID inventoryId, UpdateCommand command);

    void delete(UUID businessId, UUID inventoryId);

    /** FR-09 — theo dõi tồn kho theo từng chiến dịch. */
    List<ProductInventory> list(UUID businessId, UUID campaignId);
}
