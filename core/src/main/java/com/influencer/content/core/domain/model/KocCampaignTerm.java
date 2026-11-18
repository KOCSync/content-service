package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * BIZ-12 — phiên bản điều khoản của 1 campaign (bảng tạm, sẽ tách
 * campaign-service). Migration 026 thêm requiredPosts + campaignDurationDays
 * làm nguồn deadline cho campaign không mẫu (task view F15).
 */
public class KocCampaignTerm {

    private final UUID id;
    private final UUID campaignId;
    private final UUID businessId;
    private final String version;
    private final String content;
    private final boolean latest;
    private final int requiredPosts;
    private final int campaignDurationDays;
    private final Instant createdAt;

    private KocCampaignTerm(UUID id, UUID campaignId, UUID businessId, String version, String content,
                            boolean latest, int requiredPosts, int campaignDurationDays, Instant createdAt) {
        this.id = id;
        this.campaignId = campaignId;
        this.businessId = businessId;
        this.version = version;
        this.content = content;
        this.latest = latest;
        this.requiredPosts = requiredPosts;
        this.campaignDurationDays = campaignDurationDays;
        this.createdAt = createdAt;
    }

    /** Legacy — requiredPosts=1, durationDays=7. */
    public static KocCampaignTerm create(UUID campaignId, String version, String content, Instant now) {
        return create(campaignId, null, version, content, 1, 7, now);
    }

    /** Legacy — requiredPosts=1, durationDays=7. */
    public static KocCampaignTerm create(UUID campaignId, UUID businessId, String version,
                                         String content, Instant now) {
        return create(campaignId, businessId, version, content, 1, 7, now);
    }

    /** Business tạo terms kèm số bài yêu cầu + thời hạn. requiredPosts≥1, campaignDurationDays≥1. */
    public static KocCampaignTerm create(UUID campaignId, UUID businessId, String version,
                                         String content, int requiredPosts,
                                         int campaignDurationDays, Instant now) {
        if (campaignId == null) throw new BadRequestException("campaignId không được để trống");
        if (version == null || version.isBlank()) throw new BadRequestException("version không được để trống");
        if (requiredPosts < 1) throw new BadRequestException("requiredPosts phải >= 1");
        if (campaignDurationDays < 1) throw new BadRequestException("campaignDurationDays phải >= 1");
        Instant nowRef = now == null ? Instant.now() : now;
        return new KocCampaignTerm(UUID.randomUUID(), campaignId, businessId, version.trim(), content,
                true, requiredPosts, campaignDurationDays, nowRef);
    }

    /** Legacy restore (trước 026). */
    public static KocCampaignTerm restore(UUID id, UUID campaignId, String version, String content,
                                          boolean latest, Instant createdAt) {
        return restore(id, campaignId, null, version, content, latest, 1, 7, createdAt);
    }

    /** Legacy restore (trước 026). */
    public static KocCampaignTerm restore(UUID id, UUID campaignId, UUID businessId, String version,
                                          String content, boolean latest, Instant createdAt) {
        return restore(id, campaignId, businessId, version, content, latest, 1, 7, createdAt);
    }

    /** Restore đầy đủ (migration 026). */
    public static KocCampaignTerm restore(UUID id, UUID campaignId, UUID businessId, String version,
                                          String content, boolean latest, int requiredPosts,
                                          int campaignDurationDays, Instant createdAt) {
        return new KocCampaignTerm(id, campaignId, businessId, version, content, latest,
                requiredPosts, campaignDurationDays, createdAt);
    }

    public UUID getId() { return id; }
    public UUID getCampaignId() { return campaignId; }
    public UUID getBusinessId() { return businessId; }
    public String getVersion() { return version; }
    public String getContent() { return content; }
    public boolean isLatest() { return latest; }
    public int getRequiredPosts() { return requiredPosts; }
    public int getCampaignDurationDays() { return campaignDurationDays; }
    public Instant getCreatedAt() { return createdAt; }
}