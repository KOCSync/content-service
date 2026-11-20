package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.AiSyncCursorJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiSyncCursorJpaRepository extends JpaRepository<AiSyncCursorJpaEntity, String> {
}
