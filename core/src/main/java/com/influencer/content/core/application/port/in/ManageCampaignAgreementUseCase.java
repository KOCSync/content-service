package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocCampaignTerm;
import com.influencer.content.core.domain.model.CampaignCoupon;
import java.util.List;

import java.util.UUID;

/**
 * BIZ-12 — quản lý KOC xác nhận điều khoản (joined) trước khi tham gia campaign.
 * Gate BIZ-12: chặn shipment/draft/publish nếu KOC chưa joined campaign.
 */
public interface ManageCampaignAgreementUseCase {

    record ConfirmTermsCommand(UUID campaignId, String termsVersion, String termsContent,
                               int requiredPosts, int campaignDurationDays) {

        /** Legacy — requiredPosts=1, duration=7. */
        public ConfirmTermsCommand(UUID campaignId, String termsVersion, String termsContent) {
            this(campaignId, termsVersion, termsContent, 1, 7);
        }
    }

    /** Business tạo phiên bản terms mới nhất cho campaign. */
    KocCampaignTerm createLatestTerm(UUID businessId, ConfirmTermsCommand command);

    /** KOC xác nhận điều khoản → joined. */
    record ConfirmTermsResult(KocAgreement agreement, CampaignCoupon coupon) {}

    ConfirmTermsResult confirmTerms(UUID callerUserId, UUID campaignId);

    CampaignCoupon couponOf(UUID callerUserId, UUID campaignId);

    List<CampaignCoupon> listCoupons(UUID businessId, UUID campaignId);

    List<CampaignCoupon> backfillCoupons(UUID businessId, UUID campaignId);

    /** BIZ-12 gate: KOC đã joined campaign chưa? throw nếu chưa. */
    void assertJoined(UUID campaignId, UUID kocId);
}
