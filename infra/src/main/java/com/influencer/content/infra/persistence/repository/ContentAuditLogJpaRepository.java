package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.ContentAuditLogJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ContentAuditLogJpaRepository extends JpaRepository<ContentAuditLogJpaEntity, UUID> {
}