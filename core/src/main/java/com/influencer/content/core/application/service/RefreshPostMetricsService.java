package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.RefreshPostMetricsUseCase;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PostCaptionPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.SocialVerificationUnavailableException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.service.SocialPostUrlParser;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Lam moi so lieu bai dang theo yeu cau (khong doi trang thai post).
 * Cooldown 60s/bai; dung chung rate limiter voi job nightly.
 */
public final class RefreshPostMetricsService implements RefreshPostMetricsUseCase {

    private final PostRepositoryPort posts;
    private final PostPerformanceRepositoryPort performance;
    private final PostCaptionPort captions;
    private final Map<PlatformType, PlatformVideoQueryPort> videoQueries;
    private final PlatformApiRateLimiterPort rateLimiter;
    private final KocResolvePort kocResolve;
    private final Clock clock;

    public RefreshPostMetricsService(PostRepositoryPort posts, PostPerformanceRepositoryPort performance,
                                     PostCaptionPort captions, Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                                     PlatformApiRateLimiterPort rateLimiter, KocResolvePort kocResolve, Clock clock) {
        this.posts = Objects.requireNonNull(posts, "posts");
        this.performance = Objects.requireNonNull(performance, "performance");
        this.captions = Objects.requireNonNull(captions, "captions");
        this.videoQueries = Objects.requireNonNull(videoQueries, "videoQueries");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.kocResolve = Objects.requireNonNull(kocResolve, "kocResolve");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public PostPerformanceSnapshot refresh(UUID callerUserId, UUID callerBusinessId, boolean isKoc,
                                           boolean isModerator, UUID postId) {
        PublishedPost post = posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Cannot find post " + postId));
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (kocId == null || !kocId.equals(post.getKocId())) {
                throw new PostNotFoundException("Cannot find post " + postId);
            }
        } else if (isModerator) {
            // moderator duoc xem/lam moi moi bai
        } else if (callerBusinessId == null || !callerBusinessId.equals(post.getBusinessId())) {
            throw new OperationNotPermittedException(
                    "Only the post owner, the campaign business or a moderator may refresh metrics");
        }
        if (post.getPostUrl() == null || post.getPostUrl().isBlank()) {
            throw new ConflictException("Post has no confirmed URL yet, so there are no metrics to refresh");
        }
        List<PostPerformanceSnapshot> history = performance.findByPostId(postId);
        if (!history.isEmpty()) {
            var newest = history.stream()
                    .max(Comparator.comparing(PostPerformanceSnapshot::getCheckedAt))
                    .orElse(null);
            if (newest != null && newest.getCheckedAt() != null
                    && newest.getCheckedAt().isAfter(clock.instant().minus(Duration.ofSeconds(COOLDOWN_SECONDS)))) {
                throw new ConflictException("Metrics were refreshed less than " + COOLDOWN_SECONDS
                        + " seconds ago, please retry later");
            }
        }
        PlatformVideoQueryPort verifier = videoQueries.get(post.getPlatform());
        if (verifier == null) {
            throw new VerificationTemporarilyUnavailableException(
                    "Verification is not supported for " + post.getPlatform(), null);
        }
        String externalId = post.getExternalPostId() != null
                ? post.getExternalPostId()
                : SocialPostUrlParser.parse(post.getPlatform(), post.getPostUrl()).externalPostId();
        PlatformVideoQueryPort.VideoInfo info;
        try {
            rateLimiter.acquire(post.getPlatform());
            info = verifier.fetchVideoInfo(post.getKocId(), externalId);
        } catch (SocialVerificationUnavailableException e) {
            throw new VerificationTemporarilyUnavailableException(
                    "Cannot read metrics from the platform (token expired or account not linked)", e);
        } catch (VerificationTemporarilyUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new VerificationTemporarilyUnavailableException(
                    "Platform verification is temporarily unavailable", e);
        }
        if (!info.exists()) {
            throw new ConflictException("Post no longer exists or is not owned by the linked account");
        }
        var snapshot = PostPerformanceSnapshot.createManualRefresh(postId, post.getKocId(), post.getCampaignId(),
                info.viewCount(), info.likeCount(), info.commentCount(), info.shareCount(), clock.instant());
        performance.save(snapshot);
        captions.upsert(postId, post.getKocId(), info.title(), info.description(), info.hashtags(), clock.instant());
        return snapshot;
    }
}
