package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Chống gian lận KOC tầng 1 — mỗi lần người dùng bấm tracking URL
 * {@code /api/v1/tracking/{postId}} hệ thống ghi 1 dòng append-only
 * để doanh nghiệp đo traffic thật sinh ra từ bài đăng của KOC.
 * Không PII: chỉ lưu IP đã rút gọn (/24 IPv4) + user agent thô.
 */
public class ClickEvent {

    private final UUID id;
    private final UUID postId;
    private final UUID kocId;
    private final UUID campaignId;
    private final String ref;
    private final String ipAddress;
    private final String userAgent;
    private final Instant clickedAt;

    private ClickEvent(UUID id, UUID postId, UUID kocId, UUID campaignId, String ref,
                       String ipAddress, String userAgent, Instant clickedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.postId = Objects.requireNonNull(postId, "postId");
        this.kocId = kocId;
        this.campaignId = campaignId;
        this.ref = ref;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.clickedAt = Objects.requireNonNull(clickedAt, "clickedAt");
    }

    public static ClickEvent create(UUID postId, UUID kocId, UUID campaignId, String ref,
                                    String ipAddress, String userAgent, Instant now) {
        Objects.requireNonNull(now, "now");
        return new ClickEvent(UUID.randomUUID(), postId, kocId, campaignId, ref,
                ipAddress, userAgent, now);
    }

    public UUID getId() { return id; }
    public UUID getPostId() { return postId; }
    public UUID getKocId() { return kocId; }
    public UUID getCampaignId() { return campaignId; }
    public String getRef() { return ref; }
    public String getIpAddress() { return ipAddress; }
    public String getUserAgent() { return userAgent; }
    public Instant getClickedAt() { return clickedAt; }
}
