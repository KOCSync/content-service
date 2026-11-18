package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.CampaignCouponJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface CampaignCouponJpaRepository extends JpaRepository<CampaignCouponJpaEntity, UUID> {
    Optional<CampaignCouponJpaEntity> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);
    Optional<CampaignCouponJpaEntity> findByBusinessIdAndCampaignIdAndCode(UUID businessId, UUID campaignId, String code);
    List<CampaignCouponJpaEntity> findByBusinessIdAndCampaignIdOrderByCreatedAtAsc(UUID businessId, UUID campaignId);
    List<CampaignCouponJpaEntity> findByCampaignIdOrderByCreatedAtAsc(UUID campaignId);
}
