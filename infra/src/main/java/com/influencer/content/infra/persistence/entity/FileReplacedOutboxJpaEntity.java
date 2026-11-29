package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox event {@code upload.file-replaced} (KOC thay tệp bản nháp → upload-service xoá tệp cũ).
 * Ghi CÙNG transaction với bản nháp; publisher @Scheduled gửi Kafka thành công (get) mới đánh dấu published.
 */
@Entity
@Table(name = "content_file_replaced_outbox")
public class FileReplacedOutboxJpaEntity {

    static final String ACTOR = "content-service";

    @Id
    @Column(name = "event_id")
    public UUID eventId;

    @Column(name = "entity_id")
    public UUID entityId;

    @Column(name = "payload", columnDefinition = "text")
    public String payload;

    @Column(name = "occurred_at")
    public Instant occurredAt;

    @Column(name = "published_at")
    public Instant publishedAt;

    @Column(name = "attempts")
    public Integer attempts;

    @Column(name = "created_at")
    public Instant createdAt;

    @Column(name = "created_by")
    public String createdBy;

    @Column(name = "updated_at")
    public Instant updatedAt;

    @Column(name = "updated_by")
    public String updatedBy;

    public static FileReplacedOutboxJpaEntity of(UUID eventId, UUID entityId, String payload, Instant at) {
        FileReplacedOutboxJpaEntity e = new FileReplacedOutboxJpaEntity();
        e.eventId = eventId;
        e.entityId = entityId;
        e.payload = payload;
        e.occurredAt = at;
        e.attempts = 0;
        e.createdAt = at;
        e.createdBy = ACTOR;
        e.updatedAt = at;
        e.updatedBy = ACTOR;
        return e;
    }

    public void markAttempt(Instant now) {
        attempts = (attempts == null ? 0 : attempts) + 1;
        updatedAt = now;
        updatedBy = ACTOR + ":outbox";
    }

    public void markPublished(Instant now) {
        publishedAt = now;
        updatedAt = now;
        updatedBy = ACTOR + ":outbox";
    }
}
