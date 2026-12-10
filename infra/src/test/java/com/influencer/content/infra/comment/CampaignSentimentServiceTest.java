package com.influencer.content.infra.comment;

import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignSentimentServiceTest {
    @Test
    void onlyCampaignOwnerCanReadOrStartAnalysis() {
        UUID owner = UUID.randomUUID();
        UUID otherBusiness = UUID.randomUUID();
        UUID campaign = UUID.randomUUID();
        var service = new CampaignSentimentService(id -> owner, new JdbcTemplate(), "", "");
        try {
            assertThatThrownBy(() -> service.get(otherBusiness, campaign, false))
                    .isInstanceOf(OperationNotPermittedException.class);
            assertThatThrownBy(() -> service.get(otherBusiness, campaign, true))
                    .isInstanceOf(OperationNotPermittedException.class);
        } finally {
            service.shutdown();
        }
    }
}
