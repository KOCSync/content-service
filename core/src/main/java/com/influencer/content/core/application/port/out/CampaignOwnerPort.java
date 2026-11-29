package com.influencer.content.core.application.port.out;

import java.util.UUID;

public interface CampaignOwnerPort {
    UUID requireBusinessId(UUID campaignId);
}
