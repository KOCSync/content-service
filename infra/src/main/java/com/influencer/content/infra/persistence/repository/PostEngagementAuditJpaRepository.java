package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.PostEngagementAuditJpaEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PostEngagementAuditJpaRepository extends JpaRepository<PostEngagementAuditJpaEntity, UUID> {

    Optional<PostEngagementAuditJpaEntity> findFirstByPostIdOrderByRunNoDesc(UUID postId);

    Optional<PostEngagementAuditJpaEntity> findFirstByJobId(String jobId);

    long countByPostId(UUID postId);

    List<PostEngagementAuditJpaEntity> findByStatusInOrderByCreatedAtAsc(List<String> statuses, Pageable pageable);
}
