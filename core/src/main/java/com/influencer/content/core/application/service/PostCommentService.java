package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.FetchPostCommentsUseCase;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PostCommentRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.out.TikTokCommentPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostComment;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.service.SocialPostUrlParser;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Cache-first: trả bình luận đã lưu nếu còn trong TTL, ngược lại gọi provider
 * (nếu được cấu hình) rồi ghi đè cache. Provider lỗi nhưng đã có cache thì trả
 * cache cũ kèm cờ {@code stale} thay vì làm hỏng màn hình của người dùng.
 */
public final class PostCommentService implements FetchPostCommentsUseCase {

    static final Duration DEFAULT_CACHE_TTL = Duration.ofHours(1);
    static final String PROVIDER_NOT_CONFIGURED = "COMMENT_PROVIDER_NOT_CONFIGURED";
    static final String PROVIDER_UNAVAILABLE = "COMMENT_PROVIDER_UNAVAILABLE";
    static final String PLATFORM_NOT_SUPPORTED = "COMMENT_PLATFORM_NOT_SUPPORTED";

    private final PostRepositoryPort posts;
    private final PostCommentRepositoryPort comments;
    private final TikTokCommentPort provider;
    private final KocResolvePort kocResolve;
    private final Duration cacheTtl;
    private final Clock clock;

    public PostCommentService(PostRepositoryPort posts, PostCommentRepositoryPort comments,
                              TikTokCommentPort provider, KocResolvePort kocResolve, Clock clock) {
        this(posts, comments, provider, kocResolve, DEFAULT_CACHE_TTL, clock);
    }

    public PostCommentService(PostRepositoryPort posts, PostCommentRepositoryPort comments,
                              TikTokCommentPort provider, KocResolvePort kocResolve,
                              Duration cacheTtl, Clock clock) {
        this.posts = Objects.requireNonNull(posts, "posts");
        this.comments = Objects.requireNonNull(comments, "comments");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.kocResolve = Objects.requireNonNull(kocResolve, "kocResolve");
        this.cacheTtl = cacheTtl == null || cacheTtl.isZero() || cacheTtl.isNegative()
                ? DEFAULT_CACHE_TTL : cacheTtl;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public View fetch(UUID callerUserId, UUID callerBusinessId, boolean isKoc, boolean isModerator,
                      UUID postId) {
        PublishedPost post = requirePost(postId);
        assertCanRead(callerUserId, callerBusinessId, isKoc, isModerator, post);
        if (post.getPlatform() != PlatformType.TIKTOK) {
            return new View(false, false, null, List.of(), PLATFORM_NOT_SUPPORTED);
        }
        List<PostComment> cached = comments.findByPostId(postId);
        Instant cachedAt = newestFetchedAt(cached);
        if (cachedAt != null && cachedAt.isAfter(clock.instant().minus(cacheTtl))) {
            return new View(true, false, cachedAt, cached, null);
        }
        if (!provider.isConfigured()) {
            return cached.isEmpty()
                    ? new View(false, false, null, List.of(), PROVIDER_NOT_CONFIGURED)
                    : new View(true, true, cachedAt, cached, PROVIDER_NOT_CONFIGURED);
        }
        String postUrl = requirePostUrl(post);
        try {
            TikTokCommentPort.CommentPage page = provider.listComments(postUrl, MAX_COMMENTS);
            Instant now = clock.instant();
            List<PostComment> fetched = page.comments().stream()
                    .map(c -> toDomain(post.getId(), c, now))
                    .toList();
            comments.replaceForPost(post.getId(), fetched);
            return new View(true, false, now, fetched, null);
        } catch (RuntimeException ex) {
            if (!cached.isEmpty()) {
                return new View(true, true, cachedAt, cached, PROVIDER_UNAVAILABLE);
            }
            throw ex;
        }
    }

    private void assertCanRead(UUID callerUserId, UUID callerBusinessId, boolean isKoc,
                               boolean isModerator, PublishedPost post) {
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (kocId == null || !kocId.equals(post.getKocId())) {
                throw new PostNotFoundException("Cannot find post " + post.getId());
            }
        } else if (!isModerator && callerBusinessId != null
                && !callerBusinessId.equals(post.getBusinessId())) {
            throw new PostNotFoundException("Cannot find post " + post.getId());
        }
    }

    private static PostComment toDomain(UUID postId, TikTokCommentPort.VideoComment c, Instant now) {
        return new PostComment(UUID.randomUUID(), postId, c.commentId(), c.text(),
                Math.max(0, c.likeCount()), Math.max(0, c.replyCount()),
                c.authorName(), c.authorAvatar(), c.repliedAt(), now);
    }

    private static Instant newestFetchedAt(List<PostComment> rows) {
        return rows.stream()
                .map(PostComment::fetchedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    private static String requirePostUrl(PublishedPost post) {
        String url = post.getPostUrl();
        if (url == null || url.isBlank()) {
            throw new ConflictException(
                    "Bài chưa có URL công khai — cần xác nhận URL trước khi lấy bình luận");
        }
        return SocialPostUrlParser.parse(PlatformType.TIKTOK, url).canonicalUrl();
    }

    private PublishedPost requirePost(UUID postId) {
        return posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Cannot find post " + postId));
    }
}
