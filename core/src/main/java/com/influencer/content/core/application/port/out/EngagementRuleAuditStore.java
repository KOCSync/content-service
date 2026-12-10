package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.service.EngagementRuleConfig;
import com.influencer.content.core.domain.service.EngagementSignalRules.Result;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EngagementRuleAuditStore {
    record Evidence(EngagementRuleConfig config, Result result, List<UUID> postSnapshots, List<UUID> baselineSnapshots) {}
    record Review(UUID moderatorId, String reason, Instant reviewedAt) {}
    record Audit(UUID id, UUID postId, Instant computedAt, Evidence evidence, String summary,
                 String summaryStatus, Review review) {}

    Optional<Audit> latest(UUID postId);
    Audit saveOrReuse(Audit candidate, Instant cutoff);
    void completeSummary(UUID id, String text, String status);
    Optional<Audit> find(UUID postId, UUID assessmentId);
    Optional<Audit> review(UUID postId, UUID assessmentId, Review review);
}
