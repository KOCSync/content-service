package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.EngagementRuleAuditStore;
import com.influencer.content.core.application.port.out.EngagementRuleAuditStore.*;
import com.influencer.content.core.application.port.out.PostEngagementAuditPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.service.EngagementRuleConfig;
import com.influencer.content.core.domain.service.EngagementSignalRules;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

public final class EngagementRuleAuditService {
    private final PostRepositoryPort posts;
    private final PostPerformanceRepositoryPort performance;
    private final EngagementRuleAuditStore store;
    private final PostEngagementAuditPort ai;
    private final Clock clock;

    public EngagementRuleAuditService(PostRepositoryPort posts, PostPerformanceRepositoryPort performance,
            EngagementRuleAuditStore store, PostEngagementAuditPort ai, Clock clock) {
        this.posts = posts;
        this.performance = performance;
        this.store = store;
        this.ai = ai;
        this.clock = clock;
    }

    public Optional<Audit> latest(UUID businessId, boolean staff, UUID postId) {
        authorize(businessId, staff, postId);
        return store.latest(postId);
    }

    public Audit start(UUID businessId, boolean staff, UUID postId) {
        var post = authorize(businessId, staff, postId);
        var now = clock.instant();
        var cutoff = now.minus(Duration.ofHours(1));
        var config = EngagementRuleConfig.CURRENT;
        var cached = store.latest(postId).filter(audit -> audit.computedAt().isAfter(cutoff)
                && config.version().equals(audit.evidence().config().version()));
        if (cached.isPresent()) return cached.get();

        var history = performance.findByPostId(postId);
        var baseline = performance.findDailyBaseline(post.getKocId(), post.getPlatform(), postId,
                now.minus(Duration.ofHours(24)));
        var result = new EngagementSignalRules().evaluate(history, baseline);
        var evidence = new Evidence(config, result, history.stream().map(PostPerformanceSnapshot::getId).toList(),
                baseline.stream().map(PostPerformanceSnapshot::getId).toList());
        UUID id = UUID.randomUUID();
        boolean summarize = result.hasComputedSignals() && ai.isConfigured();
        var initial = !result.hasComputedSignals() ? "NOT_REQUESTED" : summarize ? "PENDING" : "UNAVAILABLE";
        var stored = store.saveOrReuse(new Audit(id, postId, now, evidence, null, initial, null), cutoff);
        if (!stored.id().equals(id) || !summarize) return stored;

        var calculated = result.signals().stream().filter(signal -> !"INSUFFICIENT_DATA".equals(signal.status())).toList();
        var missing = result.signals().stream().filter(signal -> "INSUFFICIENT_DATA".equals(signal.status()))
                .map(EngagementSignalRules.Signal::code).toList();
        String summary = null;
        try {
            summary = ai.summarize(calculated, missing);
        } catch (RuntimeException unavailable) {
            System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
                    "Engagement summary unavailable for audit {0}: {1}", id, unavailable.getClass().getSimpleName());
        }
        String status = summary == null || summary.isBlank() ? "UNAVAILABLE" : "READY";
        String text = "READY".equals(status) ? summary.substring(0, Math.min(1000, summary.length())) : null;
        store.completeSummary(id, text, status);
        return store.find(postId, id).orElseThrow();
    }

    public Audit review(UUID caller, boolean moderator, UUID postId, UUID assessmentId, String reason) {
        if (!moderator || caller == null) throw new OperationNotPermittedException("Only moderators may review an assessment");
        authorize(null, true, postId);
        if (reason == null || reason.isBlank() || reason.strip().length() > 1000) {
            throw new BadRequestException("Review reason must contain 1 to 1000 characters");
        }
        return store.review(postId, assessmentId, new Review(caller, reason.strip(), clock.instant()))
                .orElseThrow(() -> new PostNotFoundException("Assessment not found for post " + postId));
    }

    private com.influencer.content.core.domain.model.PublishedPost authorize(UUID businessId, boolean staff, UUID postId) {
        var post = posts.findById(postId).orElseThrow(() -> new PostNotFoundException("Post not found " + postId));
        if (!staff && (businessId == null || !businessId.equals(post.getBusinessId()))) {
            throw new OperationNotPermittedException("Only the campaign business or staff may access this assessment");
        }
        return post;
    }
}
