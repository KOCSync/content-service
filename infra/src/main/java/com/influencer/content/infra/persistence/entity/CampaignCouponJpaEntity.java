package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.CampaignCoupon;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "campaign_coupons")
public class CampaignCouponJpaEntity {
    @Id private UUID id;
    @Column(name="campaign_id", nullable=false) private UUID campaignId;
    @Column(name="koc_id", nullable=false) private UUID kocId;
    @Column(name="business_id", nullable=false) private UUID businessId;
    @Column(nullable=false) private String code;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;
    protected CampaignCouponJpaEntity() {}
    public static CampaignCouponJpaEntity from(CampaignCoupon c) {
        CampaignCouponJpaEntity e = new CampaignCouponJpaEntity();
        e.id=c.id(); e.campaignId=c.campaignId(); e.kocId=c.kocId(); e.businessId=c.businessId();
        e.code=c.code(); e.createdAt=c.createdAt(); e.updatedAt=c.updatedAt(); return e;
    }
    public CampaignCoupon toDomain() { return new CampaignCoupon(id,campaignId,kocId,businessId,code,createdAt,updatedAt); }
    public UUID getBusinessId(){return businessId;} public UUID getCampaignId(){return campaignId;}
    public UUID getKocId(){return kocId;} public String getCode(){return code;}
}
