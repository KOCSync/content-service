package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.AuditEngagementUseCase;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PostCaptionPort;
import com.influencer.content.core.application.port.out.PostEngagementAuditPort;
import com.influencer.content.core.application.port.out.PostEngagementAuditRepositoryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PostEngagementAudit;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PublishedPost;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Gom so lieu da co (snapshot + baseline + caption) -> gui AI -> luu ket qua.
 * Khong doi trang thai published post; chi ghi audit de tham khao.
 */
public final class EngagementAuditService implements AuditEngagementUseCase {

    static final Duration MIN_INTERVAL = Duration.ofHours(1);

    private final PostRepositoryPort posts;
    private final PostPerformanceRepositoryPort performance;
    private final PostCaptionPort captions;
    private final PostEngagementAuditRepositoryPort audits;
    private final PostEngagementAuditPort ai;
    private final KocResolvePort kocResolve;
    private final Clock clock;

    public EngagementAuditService(PostRepositoryPort posts, PostPerformanceRepositoryPort performance,
                                  PostCaptionPort captions, PostEngagementAuditRepositoryPort audits,
                                  PostEngagementAuditPort ai, KocResolvePort kocResolve, Clock clock) {
        this.posts = Objects.requireNonNull(posts, "posts");
        this.performance = Objects.requireNonNull(performance, "performance");
        this.captions = Objects.requireNonNull(captions, "captions");
        this.audits = Objects.requireNonNull(audits, "audits");
        this.ai = Objects.requireNonNull(ai, "ai");
        this.kocResolve = Objects.requireNonNull(kocResolve, "kocResolve");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public View start(UUID callerUserId, UUID callerBusinessId, boolean isAdmin, boolean isModerator, UUID postId) {
        PublishedPost post = requirePost(postId);
        if (!isAdmin && !isModerator) {
            if (callerBusinessId == null || !callerBusinessId.equals(post.getBusinessId())) {
                throw new OperationNotPermittedException(
                        "Only the campaign business, admin or moderator may run the engagement audit");
            }
        }
        if (!ai.isConfigured()) {
            throw new VerificationTemporarilyUnavailableException(
                    "Engagement audit AI is not configured", null);
        }
        var latest = audits.findLatestByPostId(postId);
        if (latest.isPresent() && latest.get().isPending()) {
            PostEngagementAudit pending = latest.get();
            boolean stale = pending.getUpdatedAt() != null
                    && pending.getUpdatedAt().isBefore(clock.instant().minus(MIN_INTERVAL));
            if (!stale) {
                return new View(refresh(pending));
            }
            // Job treo quá lâu (AI mất job) — đánh dấu thất bại rồi chạy lại.
            pending.fail("AI job timed out", clock.instant(), "system");
            audits.save(pending);
        }
        if (latest.isPresent() && latest.get().getStatus() == PostEngagementAudit.Status.DONE
                && latest.get().getUpdatedAt() != null
                && latest.get().getUpdatedAt().isAfter(clock.instant().minus(MIN_INTERVAL))) {
            return new View(latest.get());
        }
        return new View(submit(post, isModerator ? "moderator:" + callerUserId : "business:" + callerUserId));
    }

    @Override
    public View latest(UUID callerUserId, UUID callerBusinessId, boolean isKoc, boolean isModerator, UUID postId) {
        PublishedPost post = requirePost(postId);
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (kocId == null || !kocId.equals(post.getKocId())) {
                throw new PostNotFoundException("Cannot find post " + postId);
            }
        } else if (!isModerator && callerBusinessId != null && !callerBusinessId.equals(post.getBusinessId())) {
            throw new PostNotFoundException("Cannot find post " + postId);
        }
        var latest = audits.findLatestByPostId(postId);
        if (latest.isEmpty()) {
            return new View(null);
        }
        return new View(refresh(latest.get()));
    }

    private PostEngagementAudit submit(PublishedPost post, String actor) {
        Instant now = clock.instant();
        List<PostPerformanceSnapshot> history = performance.findByPostId(post.getId()).stream()
                .sorted(Comparator.comparing(PostPerformanceSnapshot::getCheckedAt))
                .toList();
        PostPerformanceSnapshot current = history.isEmpty() ? null : history.get(history.size() - 1);
        List<PostEngagementAuditPort.Sample> series = history.stream()
                .map(s -> new PostEngagementAuditPort.Sample(s.getCheckedAt().toString(), s.getViewCount(),
                        s.getLikeCount(), s.getCommentCount(), s.getShareCount()))
                .toList();
        var baselineSamples = performance.findDailyBaseline(post.getKocId(), post.getPlatform(), post.getId(),
                now.minus(Duration.ofDays(1)));
        var baseline = new PostEngagementAuditPort.Baseline(baselineSamples.size(),
                median(baselineSamples.stream().map(PostPerformanceSnapshot::getLikeRate).toList()),
                median(baselineSamples.stream().map(PostPerformanceSnapshot::getCommentRate).toList()),
                median(baselineSamples.stream().map(PostPerformanceSnapshot::getShareRate).toList()));
        var metrics = new PostEngagementAuditPort.Metrics(
                current == null ? null : current.getViewCount(),
                current == null ? null : current.getLikeCount(),
                current == null ? null : current.getCommentCount(),
                current == null ? null : current.getShareCount(),
                toDouble(current == null ? null : current.getEngagementRate()),
                toDouble(current == null ? null : current.getLikeRate()),
                toDouble(current == null ? null : current.getCommentRate()),
                toDouble(current == null ? null : current.getShareRate()));
        String title = null;
        String description = null;
        List<String> hashtags = List.of();
        var caption = captions.find(post.getId()).orElse(null);
        if (caption != null) {
            title = caption.title();
            description = caption.description();
            hashtags = caption.hashtags();
        }
        int runNo = (int) audits.countByPostId(post.getId()) + 1;
        String submissionId = "audit-" + post.getId() + "-" + runNo;
        var submitted = ai.submit(new PostEngagementAuditPort.AuditRequest(submissionId, post.getId(),
                post.getCampaignId(), post.getKocId(), post.getPlatform().name(),
                post.getPostUrl(), post.getPublishedAt() == null ? null : post.getPublishedAt().toString(),
                metrics, series, baseline, new PostEngagementAuditPort.Caption(title, description, hashtags)));
        PostEngagementAudit.Status initial = "done".equalsIgnoreCase(submitted.status())
                || "failed".equalsIgnoreCase(submitted.status())
                ? PostEngagementAudit.Status.PROCESSING
                : PostEngagementAudit.Status.QUEUED;
        PostEngagementAudit audit = audits.save(PostEngagementAudit.create(post.getId(), post.getCampaignId(),
                post.getKocId(), runNo, submissionId, submitted.jobId(), initial, now, actor));
        if (!"queued".equalsIgnoreCase(submitted.status())
                && !"processing".equalsIgnoreCase(submitted.status())) {
            return refresh(audit);
        }
        return audit;
    }

    /** Hoi trang thai job; loi tam thoi giu nguyen trang thai de lan sau hoi tiep. */
    PostEngagementAudit refresh(PostEngagementAudit audit) {
        if (audit == null || !audit.isPending() || audit.getJobId() == null) {
            return audit;
        }
        PostEngagementAuditPort.JobResult result;
        try {
            result = ai.get(audit.getJobId());
        } catch (RuntimeException unavailable) {
            return audit;
        }
        if (result.notFound()) {
            audit.fail("AI job not found", clock.instant(), "system");
            return audits.save(audit);
        }
        PostEngagementAudit.Status next = switch (String.valueOf(result.status()).toLowerCase()) {
            case "done" -> PostEngagementAudit.Status.DONE;
            case "failed" -> PostEngagementAudit.Status.FAILED;
            case "processing" -> PostEngagementAudit.Status.PROCESSING;
            default -> PostEngagementAudit.Status.QUEUED;
        };
        audit.track(next, result.botRisk(), result.score(), result.verdict(), result.engine(), result.model(),
                result.summary(), result.reasons(), result.error(), clock.instant(), "system");
        return audits.save(audit);
    }

    private PublishedPost requirePost(UUID postId) {
        return posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Cannot find post " + postId));
    }

    private static Double toDouble(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private static Double median(List<BigDecimal> values) {
        List<BigDecimal> present = values.stream().filter(Objects::nonNull).sorted().toList();
        if (present.isEmpty()) return null;
        int size = present.size();
        if (size % 2 == 1) return present.get(size / 2).doubleValue();
        return present.get(size / 2 - 1).add(present.get(size / 2))
                .divide(BigDecimal.valueOf(2), 6, java.math.RoundingMode.HALF_UP).doubleValue();
    }
}
