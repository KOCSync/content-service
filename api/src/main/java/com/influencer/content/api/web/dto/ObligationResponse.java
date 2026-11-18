package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.PublishingObligation;

import java.time.Instant;
import java.util.UUID;

/** Response nghĩa vụ đăng bài A5 — deadline + số bài đạt. */
public record ObligationResponse(
        UUID id,
        UUID shipmentId,
        UUID campaignId,
        UUID kocId,
        int requiredPosts,
        int verifiedPostCount,
        Instant deadline,
        String status,
        Instant createdAt) {

    public static ObligationResponse from(PublishingObligation obligation) {
        return new ObligationResponse(
                obligation.getId(),
                obligation.getShipmentId(),
                obligation.getCampaignId(),
                obligation.getKocId(),
                obligation.getRequiredPosts(),
                obligation.getVerifiedPostCount(),
                obligation.getDeadline(),
                obligation.getStatus().name(),
                obligation.getCreatedAt());
    }
}
