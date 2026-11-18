package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ProductInventory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryRepositoryPort {

    ProductInventory save(ProductInventory inventory);

    Optional<ProductInventory> findById(UUID id);

    Optional<ProductInventory> findByCampaignIdAndProductName(UUID campaignId, String productName);

    List<ProductInventory> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc theo tenant ngay ở SQL (thay findAll + lọc trong RAM). */
    List<ProductInventory> findByBusinessId(UUID businessId);

    List<ProductInventory> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<ProductInventory> findAll();

    void deleteById(UUID id);
}
