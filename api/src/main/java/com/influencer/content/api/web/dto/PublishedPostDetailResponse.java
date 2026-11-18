package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.PublishedPost;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response post chi tiết — kèm toàn bộ kết quả compliance (append-only). */
public record PublishedPostDetailResponse(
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
        String verificationFailureReason,
        List<CheckResponse> complianceChecks) {

    public record CheckResponse(UUID id, String ruleType, String result,
                                String flagReason, Instant checkedAt) {

        public static CheckResponse from(ComplianceCheck check) {
            return new CheckResponse(
                    check.getId(),
                    check.getRuleType().name(),
                    check.getResult().name(),
                    check.getFlagReason(),
                    check.getCheckedAt());
        }
    }

    public static PublishedPostDetailResponse from(PublishedPost post, List<ComplianceCheck> checks) {
        return new PublishedPostDetailResponse(
                post.getId(), post.getDraftId(), post.getCampaignId(), post.getKocId(),
                post.getPlatform().name(), post.getPostUrl(), post.getTrackingUrl(),
                post.getStatus().name(), post.getPublishedAt(), post.getFinalVerifiedAt(),
                post.getVerificationFailureReason() == null ? null
                        : post.getVerificationFailureReason().name(),
                checks.stream().map(CheckResponse::from).toList());
    }
}
