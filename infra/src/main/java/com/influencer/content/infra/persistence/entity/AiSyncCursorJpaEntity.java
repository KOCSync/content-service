package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Vị trí đã đẩy sang AI thành công, theo tên luồng (vd {@code ai-ingest-posts}). */
@Entity
@Table(name = "ai_sync_cursors")
public class AiSyncCursorJpaEntity {

    @Id
    @Column(name = "name", length = 100)
    public String name;

    @Column(name = "cursor_at")
    public Instant cursorAt;

    @Column(name = "cursor_id")
    public UUID cursorId;

    @Column(name = "created_at")
    public Instant createdAt;

    @Column(name = "created_by")
    public String createdBy;

    @Column(name = "updated_at")
    public Instant updatedAt;

    @Column(name = "updated_by")
    public String updatedBy;
}
