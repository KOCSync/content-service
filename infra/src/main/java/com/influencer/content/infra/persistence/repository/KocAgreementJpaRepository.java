package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.KocAgreementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface KocAgreementJpaRepository extends JpaRepository<KocAgreementEntity, UUID> {

    Optional<KocAgreementEntity> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);
    List<KocAgreementEntity> findByCampaignId(UUID campaignId);
}
