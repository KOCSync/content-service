package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public record CampaignCoupon(UUID id, UUID campaignId, UUID kocId, UUID businessId,
                             String code, Instant createdAt, Instant updatedAt) {
    public CampaignCoupon {
        Objects.requireNonNull(id);
        Objects.requireNonNull(campaignId);
        Objects.requireNonNull(kocId);
        Objects.requireNonNull(businessId);
        code = Objects.requireNonNull(code).trim().toUpperCase(Locale.ROOT);
    }

    public static CampaignCoupon create(UUID campaignId, UUID kocId, UUID businessId,
                                        String code, Instant now) {
        return new CampaignCoupon(UUID.randomUUID(), campaignId, kocId, businessId, code, now, now);
    }
}
