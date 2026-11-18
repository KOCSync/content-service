package com.influencer.content.infra.persistence.repository;
import com.influencer.content.infra.persistence.entity.CampaignKocCostJpaEntity; import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface CampaignKocCostJpaRepository extends JpaRepository<CampaignKocCostJpaEntity,UUID> {
 Optional<CampaignKocCostJpaEntity> findByBusinessIdAndCampaignIdAndKocId(UUID b,UUID c,UUID k);
 List<CampaignKocCostJpaEntity> findByBusinessIdAndCampaignId(UUID b,UUID c);
 List<CampaignKocCostJpaEntity> findByCampaignId(UUID c);
}
