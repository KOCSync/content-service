package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.domain.model.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

class CampaignAgreementServiceTest {
    private static final Instant NOW=Instant.parse("2026-01-01T00:00:00Z");
    private final UUID business=UUID.randomUUID(), campaign=UUID.randomUUID(), koc=UUID.randomUUID();

    @Test void confirmTerms_createsOneIdempotentCoupon() {
        FakePort port=new FakePort(); var service=service(port);
        service.createLatestTerm(business,new com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase.ConfirmTermsCommand(campaign,"v1","terms"));
        var first=service.confirmTerms(UUID.randomUUID(),campaign); var second=service.confirmTerms(UUID.randomUUID(),campaign);
        assertThat(first.coupon()).isNotNull(); assertThat(first.coupon().code()).startsWith("MOC-");
        assertThat(second.coupon().id()).isEqualTo(first.coupon().id()); assertThat(port.coupons).hasSize(1);
        assertThat(port.agreements).hasSize(1);
    }

    @Test void legacyTerm_confirmsWithoutGuessingTenantOrCoupon() {
        FakePort port=new FakePort();port.term=KocCampaignTerm.create(campaign,"v1","legacy",NOW);
        var result=service(port).confirmTerms(UUID.randomUUID(),campaign);
        assertThat(result.agreement()).isNotNull();assertThat(result.coupon()).isNull();assertThat(port.coupons).isEmpty();
    }

    private CampaignAgreementService guarded(FakePort port,String status){return new CampaignAgreementService(port,u->koc,l->{},noopObligations(),Clock.fixed(NOW,ZoneOffset.UTC),new CampaignOpenGuard(id->status));}
    private com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase.ConfirmTermsCommand cmd(){
        return new com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase.ConfirmTermsCommand(campaign,"v1","terms");}

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"CANCELLED","COMPLETED"})
    void confirmTerms_campaignDaDung_422_khongTaoThoaThuanCoupon(String status) {
        FakePort port=new FakePort(); service(port).createLatestTerm(business,cmd());
        org.assertj.core.api.Assertions.assertThatThrownBy(()->guarded(port,status).confirmTerms(UUID.randomUUID(),campaign))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(port.agreements).isEmpty(); assertThat(port.coupons).isEmpty();
    }

    @Test void confirmTerms_campaignDangTuyen_choQua() {
        FakePort port=new FakePort(); service(port).createLatestTerm(business,cmd());
        assertThat(guarded(port,"READY_TO_RECRUIT").confirmTerms(UUID.randomUUID(),campaign).agreement()).isNotNull();
    }

    @Test void confirmTerms_khongDocDuocTrangThai_503() {
        FakePort port=new FakePort();
        org.assertj.core.api.Assertions.assertThatThrownBy(()->guarded(port,null).confirmTerms(UUID.randomUUID(),campaign))
                .isInstanceOf(com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException.class);
        assertThat(port.term).isNull(); assertThat(port.agreements).isEmpty();
    }

    @Test void createTermVaBackfill_campaignDaDung_422() {
        FakePort port=new FakePort();
        org.assertj.core.api.Assertions.assertThatThrownBy(()->guarded(port,"CANCELLED").createLatestTerm(business,cmd()))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(port.term).isNull();
        port.agreements.add(KocAgreement.confirm(campaign,koc,UUID.randomUUID(),NOW));
        org.assertj.core.api.Assertions.assertThatThrownBy(()->guarded(port,"CANCELLED").backfillCoupons(business,campaign))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThat(port.coupons).isEmpty();
    }

    private CampaignAgreementService service(FakePort port){return new CampaignAgreementService(port,u->koc,l->{},noopObligations(),Clock.fixed(NOW,ZoneOffset.UTC));}
    private static ObligationRepositoryPort noopObligations(){return new ObligationRepositoryPort(){
        @Override public PublishingObligation save(PublishingObligation o){return o;}
        @Override public Optional<PublishingObligation> findById(UUID i){return Optional.empty();}
        @Override public Optional<PublishingObligation> findByShipmentId(UUID s){return Optional.empty();}
        @Override public Optional<PublishingObligation> findByCampaignIdAndKocId(UUID c,UUID k){return Optional.empty();}
        @Override public List<PublishingObligation> findByCampaignId(UUID c){return List.of();}
        @Override public List<PublishingObligation> findByKocId(UUID k){return List.of();}
        @Override public List<PublishingObligation> findOverdue(Instant n){return List.of();}
    };}
    private static final class FakePort implements CampaignAgreementPort {
        KocCampaignTerm term; List<KocAgreement> agreements=new ArrayList<>(); List<CampaignCoupon> coupons=new ArrayList<>();
        public KocCampaignTerm saveTerm(KocCampaignTerm t){term=t;return t;} public Optional<KocCampaignTerm> findLatestTerm(UUID c){return Optional.ofNullable(term);}
        public KocAgreement saveAgreement(KocAgreement a){agreements.add(a);return a;} public boolean existsJoined(UUID c,UUID k){return !agreements.isEmpty();}
        public Optional<KocAgreement> findAgreement(UUID c,UUID k){return agreements.stream().findFirst();}
        public Optional<CampaignCoupon> findCoupon(UUID c,UUID k){return coupons.stream().findFirst();}
        public CampaignCoupon saveCoupon(CampaignCoupon c){coupons.add(c);return c;}
        public List<CampaignCoupon> findCoupons(UUID b,UUID c){return coupons;} public List<KocAgreement> findAgreements(UUID c){return agreements;}
    }
}
