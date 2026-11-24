package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.infra.persistence.entity.ComplianceFlagResolutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ComplianceFlagResolutionJpaRepository
        extends JpaRepository<ComplianceFlagResolutionEntity, UUID> {

    Optional<ComplianceFlagResolutionEntity> findFirstByPostIdAndRuleTypeOrderByResolvedAtDesc(
            UUID postId, ComplianceRuleType ruleType);
}