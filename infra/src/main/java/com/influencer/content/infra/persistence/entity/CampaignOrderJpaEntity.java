package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="campaign_orders")
public class CampaignOrderJpaEntity {
    @Id public UUID id;
    @Column(name="business_id",nullable=false) public UUID businessId;
    @Column(name="campaign_id",nullable=false) public UUID campaignId;
    @Column(name="order_ref",nullable=false) public String orderRef;
    @Column(name="coupon_code") public String couponCode;
    @Column(name="coupon_id") public UUID couponId;
    @Column(name="koc_id") public UUID kocId;
    @Column(nullable=false,precision=19,scale=2) public BigDecimal amount;
    @Column(name="ordered_at",nullable=false) public Instant orderedAt;
    @Column(name="attribution_status",nullable=false) public String attributionStatus;
    @Column(name="confirmed_at",nullable=false) public Instant confirmedAt;
    @Column(nullable=false) public String source;
    @Column(name="created_at",nullable=false) public Instant createdAt;
    @Column(name="updated_at",nullable=false) public Instant updatedAt;
    protected CampaignOrderJpaEntity() {}
    public static CampaignOrderJpaEntity create(UUID businessId, UUID campaignId, String orderRef,
            String couponCode, UUID couponId, UUID kocId, BigDecimal amount, Instant orderedAt,
            String status, String source, Instant now) {
        var e=new CampaignOrderJpaEntity(); e.id=UUID.randomUUID(); e.businessId=businessId;
        e.campaignId=campaignId; e.orderRef=orderRef; e.couponCode=couponCode; e.couponId=couponId;
        e.kocId=kocId; e.amount=amount; e.orderedAt=orderedAt; e.attributionStatus=status;
        e.confirmedAt=now; e.source=source; e.createdAt=now; e.updatedAt=now; return e;
    }
}
