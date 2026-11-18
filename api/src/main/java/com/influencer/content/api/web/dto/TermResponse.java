package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.KocCampaignTerm;

import java.time.Instant;
import java.util.UUID;

/** BIZ-12 — response điều khoản campaign. */
public record TermResponse(
        UUID id,
        UUID campaignId,
        String version,
        String content,
        boolean latest,
        Instant createdAt) {

    public static TermResponse from(KocCampaignTerm term) {
        return new TermResponse(term.getId(), term.getCampaignId(), term.getVersion(),
                term.getContent(), term.isLatest(), term.getCreatedAt());
    }
}