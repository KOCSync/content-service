package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.KocCampaignTerm;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "koc_campaign_terms")
public class KocCampaignTermEntity {

    @Id
    private UUID id;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "business_id")
    private UUID businessId;

    @Column(nullable = false)
    private String version;

    @Column(columnDefinition = "text")
    private String content;

    @Column(name = "is_latest", nullable = false)
    private boolean latest;

    @Column(name = "required_posts", nullable = false)
    private int requiredPosts;

    @Column(name = "campaign_duration_days", nullable = false)
    private int campaignDurationDays;

    @Column(name = "created_at", nullable = false)
    private java.time.LocalDateTime createdAt;

    public KocCampaignTermEntity() {}

    public static KocCampaignTermEntity from(KocCampaignTerm term) {
        KocCampaignTermEntity e = new KocCampaignTermEntity();
        e.id = term.getId();
        e.campaignId = term.getCampaignId();
        e.businessId = term.getBusinessId();
        e.version = term.getVersion();
        e.content = term.getContent();
        e.latest = term.isLatest();
        e.requiredPosts = term.getRequiredPosts();
        e.campaignDurationDays = term.getCampaignDurationDays();
        e.createdAt = term.getCreatedAt().atOffset(ZoneOffset.UTC).toLocalDateTime();
        return e;
    }

    public KocCampaignTerm toDomain() {
        return KocCampaignTerm.restore(id, campaignId, businessId, version, content, latest,
                requiredPosts, campaignDurationDays, createdAt.toInstant(ZoneOffset.UTC));
    }
}