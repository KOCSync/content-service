package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.time.Instant;
import java.util.UUID;

/**
 * BIZ-12 — KOC xác nhận điều khoản = joined.
 * status=CONFIRMED là "joined" thật sự, gate cho shipment/draft/publish.
 */
public class KocAgreement {

    public enum AgreementStatus { CONFIRMED }

    private final UUID id;
    private final UUID campaignId;
    private final UUID kocId;
    private final UUID termsId;
    private final AgreementStatus status;
    private final Instant confirmedAt;

    private KocAgreement(UUID id, UUID campaignId, UUID kocId, UUID termsId,
                         AgreementStatus status, Instant confirmedAt) {
        this.id = id;
        this.campaignId = campaignId;
        this.kocId = kocId;
        this.termsId = termsId;
        this.status = status;
        this.confirmedAt = confirmedAt;
    }

    public static KocAgreement confirm(UUID campaignId, UUID kocId, UUID termsId, Instant now) {
        if (campaignId == null || kocId == null || termsId == null) {
            throw new BadRequestException("campaignId, kocId, termsId không được để trống");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        return new KocAgreement(UUID.randomUUID(), campaignId, kocId, termsId,
                AgreementStatus.CONFIRMED, nowRef);
    }

    public static KocAgreement restore(UUID id, UUID campaignId, UUID kocId, UUID termsId,
                                       AgreementStatus status, Instant confirmedAt) {
        return new KocAgreement(id, campaignId, kocId, termsId, status, confirmedAt);
    }

    public UUID getId() { return id; }
    public UUID getCampaignId() { return campaignId; }
    public UUID getKocId() { return kocId; }
    public UUID getTermsId() { return termsId; }
    public AgreementStatus getStatus() { return status; }
    public Instant getConfirmedAt() { return confirmedAt; }
}