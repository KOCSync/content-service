package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code compliance_checks}: kết quả AI check từng rule (BR-4.2/BR-4.4).
 * Append-only — mỗi lần check tạo row mới, không xóa (tra soát).
 */
public final class ComplianceCheck {

    private final UUID id;
    private final UUID postId;
    private final ComplianceRuleType ruleType;
    private final CheckResult result;
    private final String flagReason;
    private final Instant checkedAt;

    private ComplianceCheck(UUID id, UUID postId, ComplianceRuleType ruleType, CheckResult result,
                            String flagReason, Instant checkedAt) {
        this.id = id;
        this.postId = postId;
        this.ruleType = ruleType;
        this.result = result;
        this.flagReason = flagReason;
        this.checkedAt = checkedAt;
    }

    public static ComplianceCheck create(UUID postId, ComplianceRuleType ruleType,
                                         CheckResult result, String flagReason, Instant now) {
        if (postId == null || ruleType == null || result == null) {
            throw new BadRequestException("postId, ruleType, result không được để trống");
        }
        String reason = flagReason == null ? null : flagReason.trim();
        if (result == CheckResult.FAIL && (reason == null || reason.isBlank())) {
            throw new BadRequestException("Lỗi fail phải kèm flagReason cụ thể (rule " + ruleType + ")");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new ComplianceCheck(UUID.randomUUID(), postId, ruleType, result,
                reason == null || reason.isBlank() ? null : reason, nowRef);
    }

    public static ComplianceCheck restore(UUID id, UUID postId, ComplianceRuleType ruleType,
                                          CheckResult result, String flagReason, Instant checkedAt) {
        return new ComplianceCheck(id, postId, ruleType, result, flagReason, checkedAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getPostId() {
        return postId;
    }

    public ComplianceRuleType getRuleType() {
        return ruleType;
    }

    public CheckResult getResult() {
        return result;
    }

    public String getFlagReason() {
        return flagReason;
    }

    public Instant getCheckedAt() {
        return checkedAt;
    }
}
