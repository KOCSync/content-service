package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.CheckResult;

import java.util.List;
import java.util.UUID;

public interface RunComplianceUseCase {

    record CheckCommand(ComplianceRuleType ruleType, CheckResult result, String flagReason) {
    }

    /** Hệ thống chạy compliance check cho post — tự động sau publish. */
    List<ComplianceCheck> runChecks(UUID postId);
}