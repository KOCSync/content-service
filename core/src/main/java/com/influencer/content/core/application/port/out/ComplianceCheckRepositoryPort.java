package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComplianceCheckRepositoryPort {

    List<ComplianceCheck> saveAll(List<ComplianceCheck> checks);

    List<ComplianceCheck> findByPostId(UUID postId);

    Optional<ComplianceCheck> findLatestFail(UUID postId, ComplianceRuleType ruleType);
}