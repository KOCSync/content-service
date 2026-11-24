package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.time.Instant;
import java.util.UUID;

public final class ComplianceFlagResolution {

    private final UUID id;
    private final UUID postId;
    private final ComplianceRuleType ruleType;
    private final UUID moderatorId;
    private final FlagResolution resolution;
    private final String reason;
    private final Instant resolvedAt;

    private ComplianceFlagResolution(UUID id, UUID postId, ComplianceRuleType ruleType,
                                     UUID moderatorId, FlagResolution resolution,
                                     String reason, Instant resolvedAt) {
        this.id = id;
        this.postId = postId;
        this.ruleType = ruleType;
        this.moderatorId = moderatorId;
        this.resolution = resolution;
        this.reason = reason;
        this.resolvedAt = resolvedAt;
    }

    public static ComplianceFlagResolution create(UUID postId, ComplianceRuleType ruleType,
                                                  UUID moderatorId, FlagResolution resolution,
                                                  String reason, Instant now) {
        if (postId == null || ruleType == null || moderatorId == null || resolution == null) {
            throw new BadRequestException("postId, ruleType, moderatorId, resolution không được để trống");
        }
        String cleanReason = reason == null ? null : reason.trim();
        if (cleanReason == null || cleanReason.isBlank()) {
            throw new BadRequestException("reason bắt buộc khi resolve flag (rule " + ruleType + ")");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new ComplianceFlagResolution(UUID.randomUUID(), postId, ruleType, moderatorId,
                resolution, cleanReason, nowRef);
    }

    public static ComplianceFlagResolution restore(UUID id, UUID postId, ComplianceRuleType ruleType,
                                                   UUID moderatorId, FlagResolution resolution,
                                                   String reason, Instant resolvedAt) {
        return new ComplianceFlagResolution(id, postId, ruleType, moderatorId, resolution, reason, resolvedAt);
    }

    public UUID getId() { return id; }
    public UUID getPostId() { return postId; }
    public ComplianceRuleType getRuleType() { return ruleType; }
    public UUID getModeratorId() { return moderatorId; }
    public FlagResolution getResolution() { return resolution; }
    public String getReason() { return reason; }
    public Instant getResolvedAt() { return resolvedAt; }
}