package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.SampleShipment;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-1 — ngan truy cap cheo cho obligations (A5):
 * - /mine chi KOC/ADMIN; KOC truyen userId (resolve kocId).
 * - getById: BUSINESS truyen claim; KOC truyen isKoc=true + businessId null.
 * - BUSINESS thieu claim -> 403 CNT_002.
 */
@WebMvcTest(controllers = ObligationController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ObligationControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BIZ_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID SHIPMENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
    private static final UUID OBLIGATION_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e9");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeObligationUseCase useCase;

    @TestConfiguration
    static class FakeObligationUseCaseConfig {
        @Bean
        FakeObligationUseCase fakeObligationUseCase() {
            return new FakeObligationUseCase();
        }
    }

    @Test
    void mine_koc_truyenUserIdVaTraDanhSach() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/mine").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(useCase.obligation.getId().toString()));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void mine_business_biChan403() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/mine").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void mine_khongDangNhap_tra401() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/mine"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getById_business_truyenClaimVaIsKocFalse() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/" + OBLIGATION_ID)
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.obligation.getId().toString()))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedIsKoc).isFalse();
        assertThat(useCase.capturedObligationId).isEqualTo(OBLIGATION_ID);
    }

    @Test
    void getById_thieuClaim_tra403() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/" + OBLIGATION_ID)
                        .with(TestTokens.businessWithoutTenantClaim()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"))
                .andExpect(jsonPath("$.message", containsString("business_profile_id")));
    }

    @Test
    void getById_koc_truyenIsKocVaBusinessNull() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/" + OBLIGATION_ID).with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.obligation.getId().toString()));

        assertThat(useCase.capturedIsKoc).isTrue();
        assertThat(useCase.capturedBusinessId).isNull();
        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void getById_admin_khongLocTenant() throws Exception {
        mockMvc.perform(get("/api/v1/obligations/" + OBLIGATION_ID).with(TestTokens.admin()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedIsKoc).isFalse();
        assertThat(useCase.capturedBusinessId).isNull();
    }

    /** Fake ghi nhan tham so controller truyen xuong de assert claim/tenant. */
    static class FakeObligationUseCase implements ManageShipmentUseCase {
        UUID capturedBusinessId;
        UUID capturedUserId;
        UUID capturedObligationId;
        boolean capturedIsKoc;

        final PublishingObligation obligation =
                PublishingObligation.create(SHIPMENT_ID, CAMPAIGN_ID, KOC_ID, 1, 7, NOW);

        @Override
        public List<PublishingObligation> listMine(UUID callerUserId) {
            capturedUserId = callerUserId;
            return List.of(obligation);
        }

        @Override
        public PublishingObligation getObligation(UUID callerUserId, boolean isKoc,
                                                  UUID businessId, UUID obligationId) {
            capturedUserId = callerUserId;
            capturedIsKoc = isKoc;
            capturedBusinessId = businessId;
            capturedObligationId = obligationId;
            return obligation;
        }

        @Override
        public SampleShipment create(UUID businessId, CreateCommand command) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public SampleShipment ship(UUID businessId, UUID shipmentId, String trackingNo) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public void cancel(UUID businessId, UUID shipmentId) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public SampleShipment deliver(UUID callerUserId, boolean isAdmin, UUID shipmentId) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public List<SampleShipment> list(UUID businessId, UUID campaignId) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public List<SampleShipment> listMineShipments(UUID callerUserId) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public SampleShipment getById(UUID businessId, UUID shipmentId) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }

        @Override
        public int checkOverdue(Instant now) {
            throw new UnsupportedOperationException("khong dung trong test nay");
        }
    }
}
