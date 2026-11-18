package com.influencer.content.retention;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import java.time.Instant;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.retention.kafka-listener.enabled", havingValue = "true", matchIfMissing = false)
public class KafkaRetentionEventListener {
    public static final String TOPIC = "retention.events";
    private static final Logger log = LoggerFactory.getLogger(KafkaRetentionEventListener.class);

    private final ManageDraftVideoRetentionUseCase retention;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public KafkaRetentionEventListener(ManageDraftVideoRetentionUseCase retention,
                                       JdbcTemplate jdbc, ObjectMapper mapper) {
        this.retention = retention;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @KafkaListener(topics = TOPIC, groupId = "content-retention")
    @Transactional
    public void onEvent(ConsumerRecord<String, String> record) throws Exception {
        switch (record.key()) {
            case "campaign.terminal" -> onCampaignTerminal(mapper.readTree(record.value()));
            case "koc.profile.deleted" -> onKocDeleted(mapper.readTree(record.value()));
            default -> throw new IllegalArgumentException("Unknown retention event key: " + record.key());
        }
    }

    private void onCampaignTerminal(JsonNode event) throws Exception {
        if (!claim(event, "CAMPAIGN_TERMINAL", "kafka")) return;
        log.info("Processed: eventId={} type=CAMPAIGN_TERMINAL source=kafka",
                event.required("eventId").asText());
        retention.markCampaignTerminal(UUID.fromString(event.required("campaignId").asText()),
                Instant.parse(event.required("occurredAt").asText()));
    }

    private void onKocDeleted(JsonNode event) throws Exception {
        if (!claim(event, "KOC_PROFILE_DELETED", "kafka")) return;
        log.info("Processed: eventId={} type=KOC_PROFILE_DELETED source=kafka",
                event.required("eventId").asText());
        retention.markKocDeleted(UUID.fromString(event.required("kocId").asText()),
                Instant.parse(event.required("occurredAt").asText()));
    }

    private boolean claim(JsonNode event, String type, String source) {
        UUID eventId = UUID.fromString(event.required("eventId").asText());
        boolean claimed = jdbc.update("INSERT INTO retention_event_inbox(event_id,event_type,processed_at) " +
                        "VALUES (?,?,CURRENT_TIMESTAMP) ON CONFLICT (event_id) DO NOTHING",
                eventId, type) == 1;
        if (!claimed) {
            log.info("Dedupe: eventId={} type={} source=kafka (bo qua luong den lap)", eventId, type);
        }
        return claimed;
    }
}
