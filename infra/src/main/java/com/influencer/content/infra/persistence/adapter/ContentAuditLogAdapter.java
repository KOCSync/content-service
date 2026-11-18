package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.infra.persistence.entity.ContentAuditLogJpaEntity;
import com.influencer.content.infra.persistence.repository.ContentAuditLogJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ContentAuditLogAdapter implements ContentAuditLogPort {

    private final ContentAuditLogJpaRepository jpaRepository;

    public ContentAuditLogAdapter(ContentAuditLogJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public void append(ContentAuditLog log) {
        jpaRepository.save(ContentAuditLogJpaEntity.from(log));
    }
}