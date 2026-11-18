package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocCampaignTerm;
import com.influencer.content.core.domain.model.CampaignCoupon;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

/**
 * BIZ-12 — cổng ra cho KOC agreement (tạm độc lập với campaign-service).
 * Sau này campaign-service có persistence thì read qua API, bảng này làm cache.
 */
public interface CampaignAgreementPort {

    // Terms
    KocCampaignTerm saveTerm(KocCampaignTerm term);

    Optional<KocCampaignTerm> findLatestTerm(UUID campaignId);

    // Agreement
    KocAgreement saveAgreement(KocAgreement agreement);

    /** KOC đã CONFIRMED (joined) campaign này chưa? */
    boolean existsJoined(UUID campaignId, UUID kocId);

    default Optional<CampaignCoupon> findCoupon(UUID campaignId, UUID kocId) { return Optional.empty(); }
    default CampaignCoupon saveCoupon(CampaignCoupon coupon) { throw new UnsupportedOperationException(); }
    default List<CampaignCoupon> findCoupons(UUID businessId, UUID campaignId) { return List.of(); }
    default List<KocAgreement> findAgreements(UUID campaignId) { return List.of(); }
    default Optional<KocAgreement> findAgreement(UUID campaignId, UUID kocId) { return Optional.empty(); }
}
