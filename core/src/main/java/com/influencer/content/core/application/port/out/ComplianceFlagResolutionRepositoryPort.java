package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;

import java.util.Optional;
import java.util.UUID;

public interface ComplianceFlagResolutionRepositoryPort {

    ComplianceFlagResolutionRepositoryPort NO_OP = new ComplianceFlagResolutionRepositoryPort() {
        @Override
        public ComplianceFlagResolution save(ComplianceFlagResolution resolution) {
            return resolution;
        }

        @Override
        public Optional<ComplianceFlagResolution> findLatest(UUID postId, ComplianceRuleType ruleType) {
            return Optional.empty();
        }
    };

    ComplianceFlagResolution save(ComplianceFlagResolution resolution);

    Optional<ComplianceFlagResolution> findLatest(UUID postId, ComplianceRuleType ruleType);
}