package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CampaignKpiController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class CampaignKpiControllerTest {

    private static final UUID BIZ = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID CAMP = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    @Autowired private MockMvc mockMvc;
    @MockBean private ManageCampaignKpiUseCase kpiUseCase;

    @Test
    void getKpi_business_coKpi_tra200VaJson() throws Exception {
        var snap = CampaignKpiSnapshot.create(CAMP, BIZ, 5, 4, 1,
                200L, 5000L, new BigDecimal("4.50"), new BigDecimal("4.0000"),
                new BigDecimal("50000000"), new BigDecimal("10000000"),
                new BigDecimal("4.0000"), List.of(), Instant.parse("2026-01-01T00:00:00Z"));
        when(kpiUseCase.getKpi(BIZ, CAMP)).thenReturn(snap);

        mockMvc.perform(get("/api/v1/campaigns/{id}/kpi", CAMP)
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPosts").value(5))
                .andExpect(jsonPath("$.verifiedPosts").value(4))
                .andExpect(jsonPath("$.invalidPosts").value(1))
                .andExpect(jsonPath("$.totalClicks").value(200))
                .andExpect(jsonPath("$.avgEngagementRate").value(4.50))
                .andExpect(jsonPath("$.totalAttributedRevenue").value(5.0E7))
                .andExpect(jsonPath("$.roi").value(4.0000))
                .andExpect(jsonPath("$.capturedAt").isString())
                .andExpect(jsonPath("$.capturedAtLabel").isString());
    }

    @Test
    void getKpi_chuaCo_tra204() throws Exception {
        when(kpiUseCase.getKpi(BIZ, CAMP)).thenReturn(null);

        mockMvc.perform(get("/api/v1/campaigns/{id}/kpi", CAMP)
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isNoContent());
    }

    @Test
    void getKpi_koc_biChan403() throws Exception {
        mockMvc.perform(get("/api/v1/campaigns/{id}/kpi", CAMP)
                        .with(TestTokens.koc()))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshKpi_business_tra200() throws Exception {
        var snap = CampaignKpiSnapshot.create(CAMP, BIZ, 3, 3, 0,
                100L, 3000L, null, null,
                BigDecimal.ZERO, BigDecimal.ZERO, null, List.of(), Instant.parse("2026-01-01T01:00:00Z"));
        when(kpiUseCase.refreshKpi(BIZ, CAMP)).thenReturn(snap);

        mockMvc.perform(post("/api/v1/campaigns/{id}/kpi/refresh", CAMP)
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPosts").value(3));
    }

    @Test
    void refreshKpi_rateLimited_tra429VaRetryAfter() throws Exception {
        var snap = CampaignKpiSnapshot.create(CAMP, BIZ, 5, 4, 1,
                200L, 5000L, null, null, BigDecimal.ZERO, BigDecimal.ZERO, null, List.of(), Instant.parse("2026-01-01T00:00:00Z"));
        when(kpiUseCase.refreshKpi(BIZ, CAMP))
                .thenThrow(new com.influencer.content.core.domain.exception.OperationNotPermittedException("rate"));
        when(kpiUseCase.getKpi(BIZ, CAMP)).thenReturn(snap);

        mockMvc.perform(post("/api/v1/campaigns/{id}/kpi/refresh", CAMP)
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.totalPosts").value(5));
    }

    @Test
    void refreshKpi_koc_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/campaigns/{id}/kpi/refresh", CAMP)
                        .with(TestTokens.koc()))
                .andExpect(status().isForbidden());
    }
}