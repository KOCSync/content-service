package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocCampaignTerm;
import com.influencer.content.core.domain.model.CampaignCoupon;
import com.influencer.content.infra.persistence.entity.KocAgreementEntity;
import com.influencer.content.infra.persistence.entity.KocCampaignTermEntity;
import com.influencer.content.infra.persistence.repository.KocAgreementJpaRepository;
import com.influencer.content.infra.persistence.repository.KocCampaignTermJpaRepository;
import com.influencer.content.infra.persistence.repository.CampaignCouponJpaRepository;
import com.influencer.content.infra.persistence.entity.CampaignCouponJpaEntity;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

@Component
public class CampaignAgreementAdapter implements CampaignAgreementPort {

    private final KocCampaignTermJpaRepository termRepo;
    private final KocAgreementJpaRepository agreementRepo;
    private final CampaignCouponJpaRepository couponRepo;

    public CampaignAgreementAdapter(KocCampaignTermJpaRepository termRepo,
                                    KocAgreementJpaRepository agreementRepo,
                                    CampaignCouponJpaRepository couponRepo) {
        this.termRepo = termRepo;
        this.agreementRepo = agreementRepo;
        this.couponRepo = couponRepo;
    }

    @Override
    public KocCampaignTerm saveTerm(KocCampaignTerm term) {
        return termRepo.save(KocCampaignTermEntity.from(term)).toDomain();
    }

    @Override
    public Optional<KocCampaignTerm> findLatestTerm(UUID campaignId) {
        return termRepo.findFirstByCampaignIdAndLatestTrue(campaignId)
                .map(KocCampaignTermEntity::toDomain);
    }

    @Override
    public KocAgreement saveAgreement(KocAgreement agreement) {
        return agreementRepo.save(KocAgreementEntity.from(agreement)).toDomain();
    }

    @Override
    public boolean existsJoined(UUID campaignId, UUID kocId) {
        return agreementRepo.findByCampaignIdAndKocId(campaignId, kocId).isPresent();
    }

    @Override public Optional<CampaignCoupon> findCoupon(UUID campaignId, UUID kocId) {
        return couponRepo.findByCampaignIdAndKocId(campaignId, kocId).map(CampaignCouponJpaEntity::toDomain);
    }
    @Override public CampaignCoupon saveCoupon(CampaignCoupon coupon) {
        return couponRepo.saveAndFlush(CampaignCouponJpaEntity.from(coupon)).toDomain();
    }
    @Override public List<CampaignCoupon> findCoupons(UUID businessId, UUID campaignId) {
        var rows = businessId == null ? couponRepo.findByCampaignIdOrderByCreatedAtAsc(campaignId)
                : couponRepo.findByBusinessIdAndCampaignIdOrderByCreatedAtAsc(businessId, campaignId);
        return rows.stream().map(CampaignCouponJpaEntity::toDomain).toList();
    }
    @Override public List<KocAgreement> findAgreements(UUID campaignId) {
        return agreementRepo.findByCampaignId(campaignId).stream().map(KocAgreementEntity::toDomain).toList();
    }
    @Override public Optional<KocAgreement> findAgreement(UUID campaignId, UUID kocId) {
        return agreementRepo.findByCampaignIdAndKocId(campaignId,kocId).map(KocAgreementEntity::toDomain);
    }
}
