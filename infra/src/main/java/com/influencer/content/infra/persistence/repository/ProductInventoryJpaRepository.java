package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.ProductInventoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductInventoryJpaRepository extends JpaRepository<ProductInventoryEntity, UUID> {

    Optional<ProductInventoryEntity> findByCampaignIdAndProductName(UUID campaignId, String productName);

    List<ProductInventoryEntity> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc tenant ở SQL. */
    List<ProductInventoryEntity> findByBusinessId(UUID businessId);

    List<ProductInventoryEntity> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);
}
