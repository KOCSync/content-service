package com.influencer.content.core.application.port.out;

import java.util.UUID;

public interface ShopParticipantPort {
    void requireConfirmedWorkspace(UUID workspaceId, UUID campaignId, UUID kocId);
}
