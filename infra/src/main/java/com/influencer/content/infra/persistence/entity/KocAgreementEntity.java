package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocAgreement.AgreementStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "koc_agreements")
public class KocAgreementEntity {

    @Id
    private UUID id;

    @Column(name = "campaign_id", nullable = false)
    private UUID campaignId;

    @Column(name = "koc_id", nullable = false)
    private UUID kocId;

    @Column(name = "terms_id", nullable = false)
    private UUID termsId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgreementStatus status;

    @Column(name = "confirmed_at", nullable = false)
    private java.time.LocalDateTime confirmedAt;

    public KocAgreementEntity() {}

    public static KocAgreementEntity from(KocAgreement agreement) {
        KocAgreementEntity e = new KocAgreementEntity();
        e.id = agreement.getId();
        e.campaignId = agreement.getCampaignId();
        e.kocId = agreement.getKocId();
        e.termsId = agreement.getTermsId();
        e.status = agreement.getStatus();
        e.confirmedAt = agreement.getConfirmedAt().atOffset(ZoneOffset.UTC).toLocalDateTime();
        return e;
    }

    public KocAgreement toDomain() {
        return KocAgreement.restore(id, campaignId, kocId, termsId, status,
                confirmedAt.toInstant(ZoneOffset.UTC));
    }
}