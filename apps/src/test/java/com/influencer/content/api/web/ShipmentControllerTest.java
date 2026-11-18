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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-1 — ngan truy cap cheo doanh nghiep cho sample-shipments:
 * - Quyen: KOC khong goi duoc endpoint BUSINESS (403); chua dang nhap 401.
 * - Tenant: BUSINESS thieu claim business_profile_id -> 403 CNT_002 (BR-8.3).
 * - Claim truyen xuong use case: businessId cua caller; ADMIN -> null.
 */
@WebMvcTest(controllers = ShipmentController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ShipmentControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BIZ_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID SHIPMENT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeShipmentUseCase useCase;

    @TestConfiguration
    static class FakeShipmentUseCaseConfig {
        @Bean
        FakeShipmentUseCase fakeShipmentUseCase() {
            return new FakeShipmentUseCase();
        }
    }

    @Test
    void khongDangNhap_tra401() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void list_koc_biChan403() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments").with(TestTokens.koc()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void list_business_thieuClaim_tra403() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments")
                        .with(TestTokens.businessWithoutTenantClaim()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"))
                .andExpect(jsonPath("$.message", containsString("business_profile_id")));
    }

    @Test
    void list_business_truyenClaimDungVaoUseCase() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("SHIPPED"));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedCampaignId).isNull();
    }

    @Test
    void list_admin_khongLocTenant() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments").with(TestTokens.admin()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedBusinessId).isNull();
    }

    @Test
    void create_business_ganTenantVaoUseCase() throws Exception {
        mockMvc.perform(post("/api/v1/sample-shipments")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(useCase.shipment.getId().toString()))
                .andExpect(jsonPath("$.productUrl").value("https://shop.tiktok.com/view/product/123"));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedCreate.campaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(useCase.capturedCreate.requiredPosts()).isEqualTo(2);
        assertThat(useCase.capturedCreate.productUrl())
                .isEqualTo("https://shop.tiktok.com/view/product/123");
    }

    @Test
    void create_koc_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/sample-shipments")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void create_thieuClaim_tra403() throws Exception {
        mockMvc.perform(post("/api/v1/sample-shipments")
                        .with(TestTokens.businessWithoutTenantClaim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void getById_business_truyenClaimVaTraVeShipment() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments/" + SHIPMENT_ID)
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.shipment.getId().toString()));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedShipmentId).isEqualTo(SHIPMENT_ID);
    }

    @Test
    void ship_business_ghiTrackingNoVaoUseCase() throws Exception {
        mockMvc.perform(put("/api/v1/sample-shipments/" + SHIPMENT_ID + "/ship")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trackingNo\":\"VN789\"}"))
                .andExpect(status().isOk());

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedTrackingNo).isEqualTo("VN789");
    }

    @Test
    void cancel_business_tra204VaTruyenClaim() throws Exception {
        mockMvc.perform(put("/api/v1/sample-shipments/" + SHIPMENT_ID + "/cancel")
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isNoContent());

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedShipmentId).isEqualTo(SHIPMENT_ID);
    }

    @Test
    void deliver_koc_truyenUserIdVaKhongPhaiAdmin() throws Exception {
        mockMvc.perform(put("/api/v1/sample-shipments/" + SHIPMENT_ID + "/deliver")
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.shipment.getId().toString()));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedIsAdmin).isFalse();
    }

    @Test
    void deliver_business_biChan403() throws Exception {
        mockMvc.perform(put("/api/v1/sample-shipments/" + SHIPMENT_ID + "/deliver")
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void listMine_koc_truyenUserId() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments/mine").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void listMine_business_biChan403() throws Exception {
        mockMvc.perform(get("/api/v1/sample-shipments/mine").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    private static String createBody() {
        return """
                {"campaignId":"%s","kocId":"%s","productName":"Son moi",
                 "requiredPosts":2,"campaignDurationDays":7,
                 "productUrl":"https://shop.tiktok.com/view/product/123"}
                """.formatted(CAMPAIGN_ID, KOC_ID).replace("\n", "");
    }

    /** Fake ghi nhan tham so controller truyen xuong de assert claim/tenant. */
    static class FakeShipmentUseCase implements ManageShipmentUseCase {
        UUID capturedBusinessId;
        UUID capturedCampaignId;
        UUID capturedUserId;
        UUID capturedShipmentId;
        boolean capturedIsAdmin;
        String capturedTrackingNo;
        CreateCommand capturedCreate;

        final SampleShipment shipment;
        final PublishingObligation obligation;
        final List<SampleShipment> listResult = new ArrayList<>();
        final List<PublishingObligation> mineResult = new ArrayList<>();

        FakeShipmentUseCase() {
            shipment = SampleShipment.create(CAMPAIGN_ID, BIZ_A, KOC_ID, "Son moi",
                    "https://shop.tiktok.com/view/product/123", 1, 7, NOW);
            shipment.markShipped("VN123", NOW);
            listResult.add(shipment);
            obligation = PublishingObligation.create(SHIPMENT_ID, CAMPAIGN_ID, KOC_ID, 1, 7, NOW);
            mineResult.add(obligation);
        }

        @Override
        public SampleShipment create(UUID businessId, CreateCommand command) {
            capturedBusinessId = businessId;
            capturedCreate = command;
            return shipment;
        }

        @Override
        public SampleShipment ship(UUID businessId, UUID shipmentId, String trackingNo) {
            capturedBusinessId = businessId;
            capturedShipmentId = shipmentId;
            capturedTrackingNo = trackingNo;
            return shipment;
        }

        @Override
        public void cancel(UUID businessId, UUID shipmentId) {
            capturedBusinessId = businessId;
            capturedShipmentId = shipmentId;
        }

        @Override
        public SampleShipment deliver(UUID callerUserId, boolean isAdmin, UUID shipmentId) {
            capturedUserId = callerUserId;
            capturedIsAdmin = isAdmin;
            capturedShipmentId = shipmentId;
            return shipment;
        }

        @Override
        public List<SampleShipment> list(UUID businessId, UUID campaignId) {
            capturedBusinessId = businessId;
            capturedCampaignId = campaignId;
            return listResult;
        }

        @Override
        public List<SampleShipment> listMineShipments(UUID callerUserId) {
            capturedUserId = callerUserId;
            return listResult;
        }

        @Override
        public SampleShipment getById(UUID businessId, UUID shipmentId) {
            capturedBusinessId = businessId;
            capturedShipmentId = shipmentId;
            return shipment;
        }

        @Override
        public int checkOverdue(Instant now) {
            return 0;
        }

        @Override
        public List<PublishingObligation> listMine(UUID callerUserId) {
            capturedUserId = callerUserId;
            return mineResult;
        }

        @Override
        public PublishingObligation getObligation(UUID callerUserId, boolean isKoc,
                                                  UUID businessId, UUID obligationId) {
            capturedUserId = callerUserId;
            capturedBusinessId = businessId;
            return obligation;
        }
    }
}
