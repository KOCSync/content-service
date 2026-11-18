package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.SampleShipmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SampleShipmentJpaRepository extends JpaRepository<SampleShipmentEntity, UUID> {

    List<SampleShipmentEntity> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc tenant ở SQL. */
    List<SampleShipmentEntity> findByBusinessId(UUID businessId);

    List<SampleShipmentEntity> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<SampleShipmentEntity> findByKocId(UUID kocId);

    boolean existsByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    boolean existsByCampaignIdAndKocIdAndStatus(UUID campaignId, UUID kocId,
                                                com.influencer.content.core.domain.model.ShipmentStatus status);

    java.util.Optional<SampleShipmentEntity> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId);
}
