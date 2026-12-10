package com.influencer.content.api.web.dto;

import com.influencer.content.core.application.port.in.AuditEngagementUseCase;
import com.influencer.content.core.application.port.out.EngagementRuleAuditStore;
import com.influencer.content.core.domain.model.PostEngagementAudit;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response đánh giá tương tác ảo (null khi bài chưa từng được đánh giá). */
public record PostEngagementAuditResponse(
        UUID postId,
        UUID campaignId,
        UUID kocId,
        String status,
        String botRisk,
        Integer score,
        String verdict,
        String engine,
        String model,
        String summary,
        List<Reason> reasons,
        String error,
        Instant checkedAt,
        UUID assessmentId,
        String summaryStatus,
        EngagementRuleAuditStore.Evidence evidence,
        String reviewStatus,
        EngagementRuleAuditStore.Review review) {

    public record Reason(String code, String detail, String severity) { }

    public static PostEngagementAuditResponse from(AuditEngagementUseCase.View view) {
        return from(view.audit());
    }

    public static PostEngagementAuditResponse from(PostEngagementAudit audit) {
        if (audit == null) {
            return null;
        }
        return new PostEngagementAuditResponse(
                audit.getPostId(),
                audit.getCampaignId(),
                audit.getKocId(),
                audit.getStatus().name(),
                audit.getBotRisk() == null ? null : audit.getBotRisk().name(),
                audit.getScore(),
                audit.getVerdict(),
                audit.getEngine(),
                audit.getModel(),
                audit.getSummary(),
                audit.getReasons().stream()
                        .map(r -> new Reason(r.code(), r.detail(), r.severity()))
                        .toList(),
                audit.getError(),
                audit.getUpdatedAt(), null, null, null, null, null);
    }

    public static PostEngagementAuditResponse fromRules(EngagementRuleAuditStore.Audit audit) {
        var result = audit.evidence().result();
        var reasons = result.signals().stream().filter(signal -> "TRIGGERED".equals(signal.status()))
                .map(signal -> new Reason(signal.code(), "Observed: " + signal.observed()
                        + ", threshold: " + signal.threshold()
                        + (signal.interactionRatio() == null ? "" : ", interaction ratio: "
                            + signal.interactionRatio() + ", maximum: " + signal.interactionThreshold()), null))
                .toList();
        return new PostEngagementAuditResponse(audit.postId(), null, null,
                result.hasComputedSignals() ? "DONE" : "INSUFFICIENT_DATA",
                null, null, null, null, null, audit.summary(), reasons, null, audit.computedAt(),
                audit.id(), audit.summaryStatus(), audit.evidence(),
                audit.review() == null ? "UNREVIEWED" : "REVIEWED_VALID", audit.review());
    }
}
