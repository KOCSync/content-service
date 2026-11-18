package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.CampaignKpiSnapshotJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CampaignKpiSnapshotJpaRepository
        extends JpaRepository<CampaignKpiSnapshotJpaEntity, UUID> {

    Optional<CampaignKpiSnapshotJpaEntity> findFirstByCampaignIdAndBusinessIdOrderByCapturedAtDesc(
            UUID campaignId, UUID businessId);
}