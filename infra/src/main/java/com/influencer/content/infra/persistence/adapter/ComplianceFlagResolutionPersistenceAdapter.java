package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.infra.persistence.entity.ComplianceFlagResolutionEntity;
import com.influencer.content.infra.persistence.repository.ComplianceFlagResolutionJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Component
@Transactional(readOnly = true)
public class ComplianceFlagResolutionPersistenceAdapter
        implements ComplianceFlagResolutionRepositoryPort {

    private final ComplianceFlagResolutionJpaRepository jpaRepository;

    public ComplianceFlagResolutionPersistenceAdapter(
            ComplianceFlagResolutionJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public ComplianceFlagResolution save(ComplianceFlagResolution resolution) {
        return jpaRepository.save(ComplianceFlagResolutionEntity.from(resolution)).toDomain();
    }

    @Override
    public Optional<ComplianceFlagResolution> findLatest(UUID postId, ComplianceRuleType ruleType) {
        return jpaRepository
                .findFirstByPostIdAndRuleTypeOrderByResolvedAtDesc(postId, ruleType)
                .map(ComplianceFlagResolutionEntity::toDomain);
    }
}