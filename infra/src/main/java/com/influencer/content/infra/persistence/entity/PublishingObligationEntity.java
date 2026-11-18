package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.PublishingObligation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** JPA entity khớp bảng {@code publishing_obligations} (Liquibase 008 + 026). */
@Entity
@Table(name = "publishing_obligations")
public class PublishingObligationEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "shipment_id")
    private UUID shipmentId;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "koc_id", nullable = false)
    private UUID kocId;

    @Column(name = "business_id", nullable = false)
    private UUID businessId;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "required_posts", nullable = false)
    private int requiredPosts;

    @Column(name = "verified_post_count", nullable = false)
    private int verifiedPostCount;

    @Column(name = "deadline", nullable = false)
    private LocalDateTime deadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ObligationStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected PublishingObligationEntity() {
    }

    public static PublishingObligationEntity from(PublishingObligation obligation) {
        PublishingObligationEntity entity = new PublishingObligationEntity();
        entity.id = obligation.getId();
        entity.shipmentId = obligation.getShipmentId();
        entity.campaignId = obligation.getCampaignId();
        entity.kocId = obligation.getKocId();
        entity.businessId = obligation.getBusinessId();
        entity.confirmedAt = toLocal(obligation.getConfirmedAt());
        entity.requiredPosts = obligation.getRequiredPosts();
        entity.verifiedPostCount = obligation.getVerifiedPostCount();
        entity.deadline = toLocal(obligation.getDeadline());
        entity.status = obligation.getStatus();
        entity.createdAt = toLocal(obligation.getCreatedAt());
        entity.updatedAt = toLocal(obligation.getUpdatedAt());
        return entity;
    }

    /** Cập nhật entity đã nợp — đổi count/status. */
    public void apply(PublishingObligation obligation) {
        this.verifiedPostCount = obligation.getVerifiedPostCount();
        this.status = obligation.getStatus();
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public PublishingObligation toDomain() {
        return PublishingObligation.restore(id, shipmentId, campaignId, kocId, businessId,
                toInstant(confirmedAt), requiredPosts, verifiedPostCount,
                deadline.toInstant(ZoneOffset.UTC), status,
                createdAt.toInstant(ZoneOffset.UTC), toInstant(updatedAt));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static java.time.Instant toInstant(LocalDateTime local) {
        return local == null ? null : local.toInstant(ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }
}