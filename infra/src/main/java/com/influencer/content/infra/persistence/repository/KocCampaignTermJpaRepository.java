package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.KocCampaignTermEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface KocCampaignTermJpaRepository extends JpaRepository<KocCampaignTermEntity, UUID> {

    Optional<KocCampaignTermEntity> findFirstByCampaignIdAndLatestTrue(UUID campaignId);
}