package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.infra.persistence.entity.ComplianceCheckEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComplianceCheckJpaRepository extends JpaRepository<ComplianceCheckEntity, UUID> {

    List<ComplianceCheckEntity> findByPostIdOrderByCheckedAtAsc(UUID postId);

    Optional<ComplianceCheckEntity> findFirstByPostIdAndRuleTypeAndResultOrderByCheckedAtDesc(
            UUID postId, ComplianceRuleType ruleType, CheckResult result);
}
