package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.ClickEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ClickEventJpaRepository extends JpaRepository<ClickEventJpaEntity, UUID> {

    long countByPostId(UUID postId);

    long countByCampaignId(UUID campaignId);
}
