package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.domain.model.ProductInventory;
import com.influencer.content.infra.persistence.entity.ProductInventoryEntity;
import com.influencer.content.infra.persistence.repository.ProductInventoryJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho tồn kho sản phẩm mẫu (FR-09). */
@Component
@Transactional(readOnly = true)
public class ProductInventoryPersistenceAdapter implements InventoryRepositoryPort {

    private final ProductInventoryJpaRepository jpaRepository;

    public ProductInventoryPersistenceAdapter(ProductInventoryJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public ProductInventory save(ProductInventory inventory) {
        ProductInventoryEntity entity = jpaRepository.findById(inventory.getId())
                .map(existing -> {
                    existing.apply(inventory);
                    return existing;
                })
                .orElseGet(() -> ProductInventoryEntity.from(inventory));
        return jpaRepository.save(entity).toDomain();
    }

    @Override
    public Optional<ProductInventory> findById(UUID id) {
        return jpaRepository.findById(id).map(ProductInventoryEntity::toDomain);
    }

    @Override
    public Optional<ProductInventory> findByCampaignIdAndProductName(UUID campaignId, String productName) {
        return jpaRepository.findByCampaignIdAndProductName(campaignId, productName)
                .map(ProductInventoryEntity::toDomain);
    }

    @Override
    public List<ProductInventory> findByCampaignId(UUID campaignId) {
        return jpaRepository.findByCampaignId(campaignId).stream()
                .map(ProductInventoryEntity::toDomain)
                .toList();
    }

    /** SEC-1 — lọc tenant ở SQL. */
    @Override
    public List<ProductInventory> findByBusinessId(UUID businessId) {
        return jpaRepository.findByBusinessId(businessId).stream()
                .map(ProductInventoryEntity::toDomain)
                .toList();
    }

    @Override
    public List<ProductInventory> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
        return jpaRepository.findByBusinessIdAndCampaignId(businessId, campaignId).stream()
                .map(ProductInventoryEntity::toDomain)
                .toList();
    }

    @Override
    public List<ProductInventory> findAll() {
        return jpaRepository.findAll().stream()
                .map(ProductInventoryEntity::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        jpaRepository.deleteById(id);
    }
}
