package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import com.influencer.content.core.domain.model.ProductInventory;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-1 — ngan truy cap cheo doanh nghiep cho inventories:
 * - Chi BUSINESS/ADMIN goi duoc (KOC 403).
 * - BUSINESS thieu claim -> 403 CNT_002; claim truyen xuong use case.
 * - ADMIN -> businessId null (khong loc tenant).
 */
@WebMvcTest(controllers = InventoryController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class InventoryControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BIZ_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID INVENTORY_ID = UUID.fromString("00000000-0000-0000-0000-0000000000e5");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeInventoryUseCase useCase;

    @TestConfiguration
    static class FakeInventoryUseCaseConfig {
        @Bean
        FakeInventoryUseCase fakeInventoryUseCase() {
            return new FakeInventoryUseCase();
        }
    }

    @Test
    void create_business_ganTenantVaoUseCase() throws Exception {
        mockMvc.perform(post("/api/v1/inventories")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"campaignId":"%s","productName":"Son moi","totalQuantity":10}
                                """.formatted(CAMPAIGN_ID).replace("\n", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(useCase.inventory.getId().toString()));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedCreate.totalQuantity()).isEqualTo(10);
    }

    @Test
    void create_thieuClaim_tra403() throws Exception {
        mockMvc.perform(post("/api/v1/inventories")
                        .with(TestTokens.businessWithoutTenantClaim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"campaignId":"%s","productName":"Son moi","totalQuantity":10}
                                """.formatted(CAMPAIGN_ID).replace("\n", "")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"))
                .andExpect(jsonPath("$.message", containsString("business_profile_id")));
    }

    @Test
    void create_koc_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/inventories")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"campaignId":"%s","productName":"Son moi","totalQuantity":10}
                                """.formatted(CAMPAIGN_ID).replace("\n", "")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void list_business_truyenClaim() throws Exception {
        mockMvc.perform(get("/api/v1/inventories").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
    }

    @Test
    void list_admin_khongLocTenant() throws Exception {
        mockMvc.perform(get("/api/v1/inventories").with(TestTokens.admin()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedBusinessId).isNull();
    }

    @Test
    void update_business_truyenClaimVaSoLuong() throws Exception {
        mockMvc.perform(put("/api/v1/inventories/" + INVENTORY_ID)
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"totalQuantity\":25}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQuantity").value(25));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedUpdate.totalQuantity()).isEqualTo(25);
    }

    @Test
    void delete_business_tra204VaTruyenClaim() throws Exception {
        mockMvc.perform(delete("/api/v1/inventories/" + INVENTORY_ID)
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isNoContent());

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedInventoryId).isEqualTo(INVENTORY_ID);
    }

    @Test
    void delete_thieuClaim_tra403() throws Exception {
        mockMvc.perform(delete("/api/v1/inventories/" + INVENTORY_ID)
                        .with(TestTokens.businessWithoutTenantClaim()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    /** Fake ghi nhan tham so controller truyen xuong de assert claim/tenant. */
    static class FakeInventoryUseCase implements ManageInventoryUseCase {
        UUID capturedBusinessId;
        UUID capturedInventoryId;
        CreateCommand capturedCreate;
        UpdateCommand capturedUpdate;

        final ProductInventory inventory = ProductInventory.create(
                CAMPAIGN_ID, BIZ_A, "Son moi", 10, NOW);

        @Override
        public ProductInventory create(UUID businessId, CreateCommand command) {
            capturedBusinessId = businessId;
            capturedCreate = command;
            return inventory;
        }

        @Override
        public ProductInventory update(UUID businessId, UUID inventoryId, UpdateCommand command) {
            capturedBusinessId = businessId;
            capturedInventoryId = inventoryId;
            capturedUpdate = command;
            inventory.updateTotal(command.totalQuantity(), NOW);
            return inventory;
        }

        @Override
        public void delete(UUID businessId, UUID inventoryId) {
            capturedBusinessId = businessId;
            capturedInventoryId = inventoryId;
        }

        @Override
        public List<ProductInventory> list(UUID businessId, UUID campaignId) {
            capturedBusinessId = businessId;
            return List.of(inventory);
        }
    }
}
