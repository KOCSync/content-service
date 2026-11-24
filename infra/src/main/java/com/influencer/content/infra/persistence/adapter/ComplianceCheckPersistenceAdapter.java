package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.infra.persistence.entity.ComplianceCheckEntity;
import com.influencer.content.infra.persistence.repository.ComplianceCheckJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho kết quả AI compliance (compliance_checks) — append-only. */
@Component
@Transactional(readOnly = true)
public class ComplianceCheckPersistenceAdapter implements ComplianceCheckRepositoryPort {

    private final ComplianceCheckJpaRepository jpaRepository;

    public ComplianceCheckPersistenceAdapter(ComplianceCheckJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public List<ComplianceCheck> saveAll(List<ComplianceCheck> checks) {
        return jpaRepository.saveAll(checks.stream().map(ComplianceCheckEntity::from).toList())
                .stream()
                .map(ComplianceCheckEntity::toDomain)
                .toList();
    }

    @Override
    public List<ComplianceCheck> findByPostId(UUID postId) {
        return jpaRepository.findByPostIdOrderByCheckedAtAsc(postId).stream()
                .map(ComplianceCheckEntity::toDomain)
                .toList();
    }

    @Override
    public Optional<ComplianceCheck> findLatestFail(UUID postId, ComplianceRuleType ruleType) {
        return jpaRepository
                .findFirstByPostIdAndRuleTypeAndResultOrderByCheckedAtDesc(
                        postId, ruleType, CheckResult.FAIL)
                .map(ComplianceCheckEntity::toDomain);
    }
}
