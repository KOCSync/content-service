package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.PublishedPost;

import java.time.Instant;
import java.util.UUID;

/** Response bài đăng MXH (published_posts). */
public record PublishedPostResponse(
        UUID id,
        UUID draftId,
        UUID campaignId,
        UUID kocId,
        String platform,
        String postUrl,
        String trackingUrl,
        String status,
        Instant publishedAt,
        Instant finalVerifiedAt,
        String externalPostId,
        Instant lastVerifiedAt,
        String verificationFailureReason,
        /** BIZ-5 — link sản phẩm TikTok Shop (chỉ có ở response confirm-publish). */
        String productUrl) {

    public static PublishedPostResponse from(PublishedPost post) {
        return from(post, null);
    }

    public static PublishedPostResponse from(PublishedPost post, String productUrl) {
        return new PublishedPostResponse(
                post.getId(),
                post.getDraftId(),
                post.getCampaignId(),
                post.getKocId(),
                post.getPlatform().name(),
                post.getPostUrl(),
                post.getTrackingUrl(),
                post.getStatus().name(),
                post.getPublishedAt(),
                post.getFinalVerifiedAt(),
                post.getExternalPostId(),
                post.getLastVerifiedAt(),
                post.getVerificationFailureReason() == null ? null
                        : post.getVerificationFailureReason().name(),
                productUrl);
    }
}
