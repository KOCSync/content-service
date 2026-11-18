package com.influencer.content.infra.persistence.entity;
import jakarta.persistence.*;
import java.math.BigDecimal; import java.time.Instant; import java.util.UUID;
@Entity @Table(name="campaign_koc_costs")
public class CampaignKocCostJpaEntity {
 @Id public UUID id; @Column(name="campaign_id",nullable=false) public UUID campaignId;
 @Column(name="koc_id",nullable=false) public UUID kocId; @Column(name="business_id",nullable=false) public UUID businessId;
 @Column(name="koc_payment_cost",nullable=false) public BigDecimal kocPaymentCost;
 @Column(name="sample_cost",nullable=false) public BigDecimal sampleCost; @Column(nullable=false) public String currency;
 @Column(name="created_at",nullable=false) public Instant createdAt; @Column(name="updated_at",nullable=false) public Instant updatedAt;
 public CampaignKocCostJpaEntity() {}
}
