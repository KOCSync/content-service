package com.influencer.content.core.application.port.in;

import java.time.Instant;
import java.util.UUID;

public interface CampaignSentimentUseCase {
    Summary get(UUID businessId, UUID campaignId, boolean start);

    record Summary(String status, int sampleSize, int positive, int neutral, int negative,
                   int unclassified, String modelVersion, Instant updatedAt) {}
}
