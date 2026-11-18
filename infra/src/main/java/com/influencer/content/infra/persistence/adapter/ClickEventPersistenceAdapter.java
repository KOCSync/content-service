package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.domain.model.ClickEvent;
import com.influencer.content.infra.persistence.entity.ClickEventJpaEntity;
import com.influencer.content.infra.persistence.repository.ClickEventJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
public class ClickEventPersistenceAdapter implements ClickEventRepositoryPort {

    private final ClickEventJpaRepository jpaRepository;

    public ClickEventPersistenceAdapter(ClickEventJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public void save(ClickEvent event) {
        jpaRepository.save(ClickEventJpaEntity.from(event));
    }

    @Override
    public long countByCampaignId(UUID campaignId) {
        return jpaRepository.countByCampaignId(campaignId);
    }

    @Override
    public long countByPostId(UUID postId) {
        return jpaRepository.countByPostId(postId);
    }
}
