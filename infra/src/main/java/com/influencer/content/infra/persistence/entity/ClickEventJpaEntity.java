package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ClickEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Mapping {@code click_events} — chỉ insert, không update (append-only). */
@Entity
@Table(name = "click_events")
public class ClickEventJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "post_id", nullable = false)
    private UUID postId;

    @Column(name = "koc_id")
    private UUID kocId;

    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "ref", length = 128)
    private String ref;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "clicked_at", nullable = false)
    private LocalDateTime clickedAt;

    protected ClickEventJpaEntity() {
    }

    public static ClickEventJpaEntity from(ClickEvent event) {
        ClickEventJpaEntity e = new ClickEventJpaEntity();
        e.id = event.getId();
        e.postId = event.getPostId();
        e.kocId = event.getKocId();
        e.campaignId = event.getCampaignId();
        e.ref = event.getRef();
        e.ipAddress = event.getIpAddress();
        e.userAgent = truncate(event.getUserAgent(), 255);
        e.clickedAt = LocalDateTime.ofInstant(event.getClickedAt(), ZoneOffset.UTC);
        return e;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
