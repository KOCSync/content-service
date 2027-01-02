package com.influencer.content.infra.comment;

import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.domain.exception.CampaignClosedException;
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
        var service = new CampaignSentimentService(id -> owner, new JdbcTemplate(), "", "", new CampaignOpenGuard(id -> "ACTIVE"));
        try {
            assertThatThrownBy(() -> service.get(otherBusiness, campaign, false))
                    .isInstanceOf(OperationNotPermittedException.class);
            assertThatThrownBy(() -> service.get(otherBusiness, campaign, true))
                    .isInstanceOf(OperationNotPermittedException.class);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void stoppedCampaignCannotStartNewAnalysis() {
        UUID owner = UUID.randomUUID();
        UUID campaign = UUID.randomUUID();
        // JdbcTemplate không có DataSource: nếu guard không chặn trước thì sẽ lỗi khác (không phải 422).
        var service = new CampaignSentimentService(id -> owner, new JdbcTemplate(), "", "",
                new CampaignOpenGuard(id -> "CANCELLED"));
        try {
            assertThatThrownBy(() -> service.get(owner, campaign, true))
                    .isInstanceOf(CampaignClosedException.class);
            // Người khác vẫn bị 403 trước (không lộ trạng thái campaign).
            assertThatThrownBy(() -> service.get(UUID.randomUUID(), campaign, true))
                    .isInstanceOf(OperationNotPermittedException.class);
        } finally {
            service.shutdown();
        }
    }
}
