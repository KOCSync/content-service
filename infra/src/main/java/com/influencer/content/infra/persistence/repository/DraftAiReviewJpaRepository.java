package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.DraftAiReviewJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DraftAiReviewJpaRepository extends JpaRepository<DraftAiReviewJpaEntity, UUID> {

    Optional<DraftAiReviewJpaEntity> findFirstByDraftIdOrderByCreatedAtDescRunNoDesc(UUID draftId);

    long countByDraftId(UUID draftId);
}
