package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "content_audit_log")
public class ContentAuditLogJpaEntity {

    @Id @Column(name = "id", nullable = false)
    private UUID id;
    @Column(name = "business_id")
    private UUID businessId;
    @Column(name = "koc_id")
    private UUID kocId;
    @Column(name = "entity_type", nullable = false, length = 32)
    private String entityType;
    @Column(name = "entity_id")
    private UUID entityId;
    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 64)
    private ContentAuditEventType eventType;
    @Column(name = "status_from", length = 32)
    private String statusFrom;
    @Column(name = "status_to", length = 32)
    private String statusTo;
    @Column(name = "actor_id")
    private UUID actorId;
    @Column(name = "payload_summary", columnDefinition = "text")
    private String payloadSummary;
    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    protected ContentAuditLogJpaEntity() {}

    public static ContentAuditLogJpaEntity from(ContentAuditLog log) {
        ContentAuditLogJpaEntity e = new ContentAuditLogJpaEntity();
        e.id = log.getId();
        e.businessId = log.getBusinessId();
        e.kocId = log.getKocId();
        e.entityType = log.getEntityType();
        e.entityId = log.getEntityId();
        e.eventType = log.getEventType();
        e.statusFrom = log.getStatusFrom();
        e.statusTo = log.getStatusTo();
        e.actorId = log.getActorId();
        e.payloadSummary = log.getPayloadSummary();
        e.occurredAt = LocalDateTime.ofInstant(log.getOccurredAt(), ZoneOffset.UTC);
        return e;
    }
}