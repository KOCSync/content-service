package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.infra.persistence.entity.PublishingObligationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ObligationJpaRepository extends JpaRepository<PublishingObligationEntity, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select o from PublishingObligationEntity o where o.id = :id")
    Optional<PublishingObligationEntity> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);

    Optional<PublishingObligationEntity> findByShipmentId(UUID shipmentId);

    Optional<PublishingObligationEntity> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    List<PublishingObligationEntity> findByKocId(UUID kocId);

    /** Scheduler — OPEN quá deadline. */
    List<PublishingObligationEntity> findByStatusAndDeadlineBefore(ObligationStatus status,
                                                                   LocalDateTime deadline);
}
