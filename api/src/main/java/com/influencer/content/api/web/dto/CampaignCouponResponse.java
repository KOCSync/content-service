package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.CampaignCoupon;
import java.time.Instant;
import java.util.UUID;

public record CampaignCouponResponse(UUID id, UUID campaignId, UUID kocId, String code, Instant createdAt) {
    public static CampaignCouponResponse from(CampaignCoupon c) {
        return new CampaignCouponResponse(c.id(), c.campaignId(), c.kocId(), c.code(), c.createdAt());
    }
}
