package com.influencer.content.infra.persistence.repository;
import com.influencer.content.infra.persistence.entity.CampaignOrderJpaEntity; import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface CampaignOrderJpaRepository extends JpaRepository<CampaignOrderJpaEntity,UUID> {
 boolean existsByBusinessIdAndOrderRef(UUID businessId,String orderRef);
 List<CampaignOrderJpaEntity> findByBusinessIdAndCampaignId(UUID businessId,UUID campaignId);
 List<CampaignOrderJpaEntity> findByCampaignId(UUID campaignId);
}
