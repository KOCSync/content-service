package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.infra.persistence.entity.PublishingObligationEntity;
import com.influencer.content.infra.persistence.repository.ObligationJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho nghĩa vụ đăng bài A5 (publishing_obligations). */
@Component
@Transactional(readOnly = true)
public class ObligationPersistenceAdapter implements ObligationRepositoryPort {

    private final ObligationJpaRepository jpaRepository;

    public ObligationPersistenceAdapter(ObligationJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public PublishingObligation save(PublishingObligation obligation) {
        PublishingObligationEntity entity = jpaRepository.findById(obligation.getId())
                .map(existing -> {
                    existing.apply(obligation);
                    return existing;
                })
                .orElseGet(() -> PublishingObligationEntity.from(obligation));
        return jpaRepository.save(entity).toDomain();
    }

    @Override
    public Optional<PublishingObligation> findById(UUID id) {
        return jpaRepository.findById(id).map(PublishingObligationEntity::toDomain);
    }

    @Override
    public Optional<PublishingObligation> findByIdForUpdate(UUID id) {
        return jpaRepository.findByIdForUpdate(id).map(PublishingObligationEntity::toDomain);
    }

    @Override
    public Optional<PublishingObligation> findByShipmentId(UUID shipmentId) {
        return jpaRepository.findByShipmentId(shipmentId).map(PublishingObligationEntity::toDomain);
    }

    @Override
    public Optional<PublishingObligation> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.findFirstByCampaignIdAndKocId(campaignId, kocId)
                .map(PublishingObligationEntity::toDomain);
    }

    @Override
    public List<PublishingObligation> findByCampaignId(UUID campaignId) {
        // Phase 2: Business GET /tasks — cần JPA method findByCampaignId + join bussiness_id
        return List.of();
    }

    @Override
    public List<PublishingObligation> findByKocId(UUID kocId) {
        return jpaRepository.findByKocId(kocId).stream()
                .map(PublishingObligationEntity::toDomain)
                .toList();
    }

    @Override
    public List<PublishingObligation> findOverdue(java.time.Instant now) {
        LocalDateTime deadline = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        return jpaRepository.findByStatusAndDeadlineBefore(ObligationStatus.OPEN, deadline).stream()
                .map(PublishingObligationEntity::toDomain)
                .toList();
    }
}
