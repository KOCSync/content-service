package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.domain.model.SampleShipment;
import com.influencer.content.core.domain.model.ShipmentStatus;
import com.influencer.content.infra.persistence.entity.SampleShipmentEntity;
import com.influencer.content.infra.persistence.repository.SampleShipmentJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho yêu cầu vận chuyển sản phẩm mẫu (FR-09/FR-10). */
@Component
@Transactional(readOnly = true)
public class SampleShipmentPersistenceAdapter implements ShipmentRepositoryPort {

    private final SampleShipmentJpaRepository jpaRepository;

    public SampleShipmentPersistenceAdapter(SampleShipmentJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public SampleShipment save(SampleShipment shipment) {
        SampleShipmentEntity entity = jpaRepository.findById(shipment.getId())
                .map(existing -> {
                    existing.apply(shipment);
                    return existing;
                })
                .orElseGet(() -> SampleShipmentEntity.from(shipment));
        return jpaRepository.save(entity).toDomain();
    }

    @Override
    public Optional<SampleShipment> findById(UUID id) {
        return jpaRepository.findById(id).map(SampleShipmentEntity::toDomain);
    }

    @Override
    public List<SampleShipment> findByCampaignId(UUID campaignId) {
        return jpaRepository.findByCampaignId(campaignId).stream()
                .map(SampleShipmentEntity::toDomain)
                .toList();
    }

    /** SEC-1 — lọc tenant ở SQL. */
    @Override
    public List<SampleShipment> findByBusinessId(UUID businessId) {
        return jpaRepository.findByBusinessId(businessId).stream()
                .map(SampleShipmentEntity::toDomain)
                .toList();
    }

    @Override
    public List<SampleShipment> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
        return jpaRepository.findByBusinessIdAndCampaignId(businessId, campaignId).stream()
                .map(SampleShipmentEntity::toDomain)
                .toList();
    }

    @Override
    public List<SampleShipment> findAll() {
        return jpaRepository.findAll().stream()
                .map(SampleShipmentEntity::toDomain)
                .toList();
    }

    @Override
    public List<SampleShipment> findByKocId(UUID kocId) {
        return jpaRepository.findByKocId(kocId).stream()
                .map(SampleShipmentEntity::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        jpaRepository.deleteById(id);
    }

    /** Gate BR-3.2 — có lô hàng cho campaign + KOC này chưa? */
    @Override
    public boolean existsByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.existsByCampaignIdAndKocId(campaignId, kocId);
    }

    /** Gate BR-3.2 — đã DELIVERED (KOC xác nhận nhận hàng) chưa? */
    @Override
    public boolean existsDeliveredByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.existsByCampaignIdAndKocIdAndStatus(campaignId, kocId,
                ShipmentStatus.DELIVERED);
    }

    /** Suy businessId (tenant BR-8.3) cho draft từ lô hàng. */
    @Override
    public Optional<SampleShipment> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.findFirstByCampaignIdAndKocId(campaignId, kocId)
                .map(SampleShipmentEntity::toDomain);
    }
}
