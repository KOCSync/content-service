package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.KocAgreement;

import java.time.Instant;
import java.util.UUID;

/** BIZ-12 — response KOC xác nhận điều khoản. */
public record AgreementResponse(
        UUID id,
        UUID campaignId,
        UUID kocId,
        UUID termsId,
        String status,
        Instant confirmedAt,
        CampaignCouponResponse coupon) {

    public static AgreementResponse from(KocAgreement agreement) {
        return from(agreement, null);
    }
    public static AgreementResponse from(KocAgreement agreement, com.influencer.content.core.domain.model.CampaignCoupon coupon) {
        return new AgreementResponse(agreement.getId(), agreement.getCampaignId(),
                agreement.getKocId(), agreement.getTermsId(),
                agreement.getStatus().name(), agreement.getConfirmedAt(),
                coupon == null ? null : CampaignCouponResponse.from(coupon));
    }
}
