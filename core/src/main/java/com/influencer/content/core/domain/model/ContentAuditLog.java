package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class ContentAuditLog {

    public static final String ENTITY_SHIPMENT = "SAMPLE_SHIPMENT";
    public static final String ENTITY_OBLIGATION = "PUBLISHING_OBLIGATION";
    public static final String ENTITY_DRAFT = "CONTENT_DRAFT";
    public static final String ENTITY_POST = "PUBLISHED_POST";
    public static final String ENTITY_TERM = "KOC_CAMPAIGN_TERM";
    public static final String ENTITY_AGREEMENT = "KOC_AGREEMENT";
    public static final String ENTITY_INVENTORY = "PRODUCT_INVENTORY";

    private final UUID id;
    private final UUID businessId;
    private final UUID kocId;
    private final String entityType;
    private final UUID entityId;
    private final ContentAuditEventType eventType;
    private final String statusFrom;
    private final String statusTo;
    private final UUID actorId;
    private final String payloadSummary;
    private final Instant occurredAt;

    private ContentAuditLog(UUID id, UUID businessId, UUID kocId, String entityType, UUID entityId,
                            ContentAuditEventType eventType, String statusFrom, String statusTo,
                            UUID actorId, String payloadSummary, Instant occurredAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.businessId = businessId;
        this.kocId = kocId;
        this.entityType = Objects.requireNonNull(entityType, "entityType");
        this.entityId = entityId;
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.statusFrom = statusFrom;
        this.statusTo = statusTo;
        this.actorId = actorId;
        this.payloadSummary = payloadSummary;
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
    }

    public static ContentAuditLog append(UUID businessId, UUID kocId, String entityType, UUID entityId,
                                         ContentAuditEventType eventType, String statusFrom, String statusTo,
                                         UUID actorId, String payloadSummary, Instant occurredAt) {
        return new ContentAuditLog(UUID.randomUUID(), businessId, kocId, entityType, entityId, eventType,
                statusFrom, statusTo, actorId, payloadSummary, occurredAt);
    }

    public static String json(Object... keyValuePairs) {
        List<Object> pairs = new ArrayList<>();
        for (int i = 0; i + 1 < keyValuePairs.length; i += 2) {
            Object key = keyValuePairs[i];
            Object value = keyValuePairs[i + 1];
            if (key != null && value != null && !String.valueOf(value).isBlank()) {
                pairs.add(key);
                pairs.add(String.valueOf(value));
            }
        }
        if (pairs.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < pairs.size(); i += 2) {
            if (i > 0) sb.append(',');
            sb.append('"').append(pairs.get(i)).append("\":\"").append(pairs.get(i + 1)).append('"');
        }
        return sb.append('}').toString();
    }

    public UUID getId() { return id; }
    public UUID getBusinessId() { return businessId; }
    public UUID getKocId() { return kocId; }
    public String getEntityType() { return entityType; }
    public UUID getEntityId() { return entityId; }
    public ContentAuditEventType getEventType() { return eventType; }
    public String getStatusFrom() { return statusFrom; }
    public String getStatusTo() { return statusTo; }
    public UUID getActorId() { return actorId; }
    public String getPayloadSummary() { return payloadSummary; }
    public Instant getOccurredAt() { return occurredAt; }
}