package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ContentDraft;

import java.time.Instant;
import java.util.UUID;

public interface ManageDraftVideoRetentionUseCase {
    void markCampaignTerminal(UUID campaignId, Instant occurredAt);
    void markKocDeleted(UUID kocId, Instant occurredAt);
    ContentDraft placeLegalHold(UUID draftId, Instant holdUntil, String reason, UUID actorId);
    ContentDraft clearLegalHold(UUID draftId, UUID actorId);
}
