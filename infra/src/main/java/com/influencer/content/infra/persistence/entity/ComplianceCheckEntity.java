package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** JPA entity khớp bảng {@code compliance_checks} (Liquibase 006 tạo). Append-only. */
@Entity
@Table(name = "compliance_checks")
public class ComplianceCheckEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "post_id", nullable = false)
    private UUID postId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false)
    private ComplianceRuleType ruleType;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false)
    private CheckResult result;

    @Column(name = "flag_reason")
    private String flagReason;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    protected ComplianceCheckEntity() {
    }

    public static ComplianceCheckEntity from(ComplianceCheck check) {
        ComplianceCheckEntity entity = new ComplianceCheckEntity();
        entity.id = check.getId();
        entity.postId = check.getPostId();
        entity.ruleType = check.getRuleType();
        entity.result = check.getResult();
        entity.flagReason = check.getFlagReason();
        entity.checkedAt = toLocal(check.getCheckedAt());
        return entity;
    }

    public ComplianceCheck toDomain() {
        return ComplianceCheck.restore(id, postId, ruleType, result, flagReason,
                checkedAt.toInstant(ZoneOffset.UTC));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
