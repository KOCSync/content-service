package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.SampleShipment;
import com.influencer.content.core.domain.model.ShipmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * JPA entity khớp bảng {@code sample_shipments} (FR-09/FR-10 — Liquibase tạo).
 * Timestamp = timestamp without time zone nên dùng LocalDateTime.
 */
@Entity
@Table(name = "sample_shipments")
public class SampleShipmentEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "business_id")
    private UUID businessId;

    @Column(name = "koc_id", nullable = false)
    private UUID kocId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    /** BIZ-5 — link san pham TikTok Shop de KOC gan vao bai. */
    @Column(name = "product_url")
    private String productUrl;

    /** A5 — số bài KOC phải đăng (default 1). */
    @Column(name = "required_posts", nullable = false)
    private int requiredPosts;

    /** A5 — số ngày từ lúc nhận tới chót đăng (default 7). */
    @Column(name = "campaign_duration_days", nullable = false)
    private int campaignDurationDays;

    @Column(name = "tracking_no")
    private String trackingNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ShipmentStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "shipped_at")
    private LocalDateTime shippedAt;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    protected SampleShipmentEntity() {
    }

    public static SampleShipmentEntity from(SampleShipment shipment) {
        SampleShipmentEntity entity = new SampleShipmentEntity();
        entity.id = shipment.getId();
        entity.campaignId = shipment.getCampaignId();
        entity.businessId = shipment.getBusinessId();
        entity.kocId = shipment.getKocId();
        entity.productName = shipment.getProductName();
        entity.productUrl = shipment.getProductUrl();
        entity.requiredPosts = shipment.getRequiredPosts();
        entity.campaignDurationDays = shipment.getCampaignDurationDays();
        entity.trackingNo = shipment.getTrackingNo();
        entity.status = shipment.getStatus();
        entity.createdAt = toLocal(shipment.getCreatedAt());
        entity.shippedAt = toLocal(shipment.getShippedAt());
        entity.receivedAt = toLocal(shipment.getReceivedAt());
        return entity;
    }

    /** Cập nhật entity đã nạp từ DB (giữ nguyên id/createdAt). */
    public void apply(SampleShipment shipment) {
        this.trackingNo = shipment.getTrackingNo();
        this.status = shipment.getStatus();
        this.shippedAt = toLocal(shipment.getShippedAt());
        this.receivedAt = toLocal(shipment.getReceivedAt());
    }

    public SampleShipment toDomain() {
        return SampleShipment.restore(id, campaignId, businessId, kocId, productName, productUrl,
                requiredPosts, campaignDurationDays, trackingNo, status,
                createdAt.toInstant(ZoneOffset.UTC),
                shippedAt == null ? null : shippedAt.toInstant(ZoneOffset.UTC),
                receivedAt == null ? null : receivedAt.toInstant(ZoneOffset.UTC));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }
}
