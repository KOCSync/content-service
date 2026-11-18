package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.infra.persistence.entity.PublishingObligationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ObligationJpaRepository extends JpaRepository<PublishingObligationEntity, UUID> {

    Optional<PublishingObligationEntity> findByShipmentId(UUID shipmentId);

    Optional<PublishingObligationEntity> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    List<PublishingObligationEntity> findByKocId(UUID kocId);

    /** Scheduler — OPEN quá deadline. */
    List<PublishingObligationEntity> findByStatusAndDeadlineBefore(ObligationStatus status,
                                                                   LocalDateTime deadline);
}
