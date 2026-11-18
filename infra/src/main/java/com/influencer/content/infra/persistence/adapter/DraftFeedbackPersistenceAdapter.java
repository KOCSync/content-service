package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.infra.persistence.entity.DraftFeedbackEntity;
import com.influencer.content.infra.persistence.repository.DraftFeedbackJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Adapter JPA cho phản hồi review (draft_feedbacks) — append-only. */
@Component
@Transactional(readOnly = true)
public class DraftFeedbackPersistenceAdapter implements FeedbackRepositoryPort {

    private final DraftFeedbackJpaRepository jpaRepository;

    public DraftFeedbackPersistenceAdapter(DraftFeedbackJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public DraftFeedback save(DraftFeedback feedback) {
        return jpaRepository.save(DraftFeedbackEntity.from(feedback)).toDomain();
    }

    @Override
    public List<DraftFeedback> findByDraftId(UUID draftId) {
        return jpaRepository.findByDraftIdOrderByCreatedAtAsc(draftId).stream()
                .map(DraftFeedbackEntity::toDomain)
                .toList();
    }
}
