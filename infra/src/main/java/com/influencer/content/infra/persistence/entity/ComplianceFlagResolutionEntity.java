package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.FlagResolution;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "compliance_flag_resolutions")
public class ComplianceFlagResolutionEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "post_id", nullable = false)
    private UUID postId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false)
    private ComplianceRuleType ruleType;

    @Column(name = "moderator_id", nullable = false)
    private UUID moderatorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resolution", nullable = false)
    private FlagResolution resolution;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "resolved_at", nullable = false)
    private LocalDateTime resolvedAt;

    protected ComplianceFlagResolutionEntity() {
    }

    public static ComplianceFlagResolutionEntity from(ComplianceFlagResolution resolution) {
        ComplianceFlagResolutionEntity entity = new ComplianceFlagResolutionEntity();
        entity.id = resolution.getId();
        entity.postId = resolution.getPostId();
        entity.ruleType = resolution.getRuleType();
        entity.moderatorId = resolution.getModeratorId();
        entity.resolution = resolution.getResolution();
        entity.reason = resolution.getReason();
        entity.resolvedAt = LocalDateTime.ofInstant(resolution.getResolvedAt(), ZoneOffset.UTC);
        return entity;
    }

    public ComplianceFlagResolution toDomain() {
        return ComplianceFlagResolution.restore(id, postId, ruleType, moderatorId, resolution, reason,
                resolvedAt.toInstant(ZoneOffset.UTC));
    }
}