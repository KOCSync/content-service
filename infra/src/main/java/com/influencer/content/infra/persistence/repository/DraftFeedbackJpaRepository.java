package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.DraftFeedbackEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DraftFeedbackJpaRepository extends JpaRepository<DraftFeedbackEntity, UUID> {

    List<DraftFeedbackEntity> findByDraftIdOrderByCreatedAtAsc(UUID draftId);
}
