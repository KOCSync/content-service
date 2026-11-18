package com.influencer.content.retention;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaRetentionEventListenerTest {
    private final ManageDraftVideoRetentionUseCase retention = mock(ManageDraftVideoRetentionUseCase.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final KafkaRetentionEventListener listener =
            new KafkaRetentionEventListener(retention, jdbc, new ObjectMapper());

    @Test
    void campaignEventMoiDuocXuLy() throws Exception {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        String body = campaignBody(UUID.randomUUID(), UUID.randomUUID());

        listener.onEvent(new ConsumerRecord<>("retention.events", 0, 0, "campaign.terminal", body));

        verify(retention).markCampaignTerminal(any(), any());
    }

    @Test
    void eventTrungTuHaiDuongBiInboxBoQua() throws Exception {
        // Cung eventId bi inbox bo qua (dedupe).
        UUID eventId = UUID.randomUUID();
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1).thenReturn(0);

        listener.onEvent(new ConsumerRecord<>("retention.events", 0, 0, "campaign.terminal", campaignBody(eventId, UUID.randomUUID())));
        listener.onEvent(new ConsumerRecord<>("retention.events", 0, 0, "campaign.terminal", campaignBody(eventId, UUID.randomUUID())));

        verify(retention, times(1)).markCampaignTerminal(any(), any());
    }

    @Test
    void eventKocXoaDuocXuLy() throws Exception {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        listener.onEvent(new ConsumerRecord<>("retention.events", 0, 0, "koc.profile.deleted",
                "{\"eventId\":\"" + UUID.randomUUID()
                + "\",\"kocId\":\"" + UUID.randomUUID() + "\",\"occurredAt\":\"2026-01-01T00:00:00Z\"}"));

        verify(retention).markKocDeleted(any(), any());
    }

    @Test
    void keyLaXeDuocChuyenSangXuLyLoi() {
        assertThrows(IllegalArgumentException.class,
                () -> listener.onEvent(new ConsumerRecord<>("retention.events", 0, 0,
                        "unknown.key", "{}")));

        verify(retention, never()).markCampaignTerminal(any(), any());
        verify(retention, never()).markKocDeleted(any(), any());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private String campaignBody(UUID eventId, UUID campaignId) {
        return "{\"eventId\":\"" + eventId + "\",\"campaignId\":\"" + campaignId
                + "\",\"occurredAt\":\"" + Instant.parse("2026-01-01T00:00:00Z") + "\"}";
    }
}
