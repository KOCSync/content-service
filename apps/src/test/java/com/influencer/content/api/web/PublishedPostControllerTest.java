package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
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
 * SEC-1 — ngan truy cap cheo doanh nghiep cho published-posts:
 * - Quyen: KOC publish/confirm/republish; ADMIN+MODERATOR compliance-checks.
 * - MODERATOR xem toan bo post (intent da chot) -> businessId null.
 * - BUSINESS thieu claim -> 403 CNT_002; truyen claim vao use case.
 */
@WebMvcTest(controllers = PublishedPostController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class PublishedPostControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BIZ_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID POST_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakePostUseCase useCase;

    @TestConfiguration
    static class FakePostUseCaseConfig {
        @Bean
        FakePostUseCase fakePostUseCase() {
            return new FakePostUseCase();
        }

        @Bean
        ComplianceFlagResolutionRepositoryPort flagResolutionRepo() {
            return ComplianceFlagResolutionRepositoryPort.NO_OP;
        }

        @Bean
        com.influencer.content.core.application.port.in.RefreshPostMetricsUseCase refreshPostMetricsUseCase() {
            return (callerUserId, callerBusinessId, isKoc, isModerator, postId) ->
                    com.influencer.content.core.domain.model.PostPerformanceSnapshot.createManualRefresh(
                            postId, KOC_ID, CAMPAIGN_ID, 100, 10, 3, 1, NOW);
        }

        @Bean
        com.influencer.content.core.application.port.in.GetCampaignPublishedPostMetricsUseCase
        getCampaignPublishedPostMetricsUseCase() {
            return (businessId, campaignId) -> java.util.List.of();
        }
    }

    @Test
    void publish_koc_tra201VaTruyenUserId() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"draftId\":\"" + DRAFT_ID + "\",\"platform\":\"TIKTOK\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(useCase.post.getId().toString()));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedPublish.draftId()).isEqualTo(DRAFT_ID);
    }

    @Test
    void publish_business_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"draftId\":\"" + DRAFT_ID + "\",\"platform\":\"TIKTOK\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void complianceChecks_admin_tra201VaKhongLocTenant() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/" + POST_ID + "/compliance-checks")
                        .with(TestTokens.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(complianceBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(useCase.post.getId().toString()));

        assertThat(useCase.capturedRunCompliancePostId).isEqualTo(POST_ID);
        assertThat(useCase.capturedGetByIdBusinessId).isNull();
        assertThat(useCase.capturedChecks).hasSize(1);
    }

    @Test
    void complianceChecks_moderator_tra201VaXemTatCa() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/" + POST_ID + "/compliance-checks")
                        .with(TestTokens.moderator())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(complianceBody()))
                .andExpect(status().isCreated());

        assertThat(useCase.capturedGetByIdBusinessId).isNull();
    }

    @Test
    void complianceChecks_business_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/" + POST_ID + "/compliance-checks")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(complianceBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void confirmPublish_koc_truyenUserIdVaPostUrl() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/" + POST_ID + "/confirm-publish")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postUrl\":\"https://www.tiktok.com/@koc/video/1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.post.getId().toString()))
                .andExpect(jsonPath("$.productUrl").value(useCase.productUrl));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedConfirm.postUrl()).contains("tiktok.com");
    }

    @Test
    void confirmPublish_business_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/" + POST_ID + "/confirm-publish")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postUrl\":\"https://www.tiktok.com/@koc/video/1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void republish_koc_truyenUserId() throws Exception {
        mockMvc.perform(put("/api/v1/published-posts/" + POST_ID + "/republish")
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.post.getId().toString()));

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void list_moderator_xemTatCaKhongLocTenant() throws Exception {
        mockMvc.perform(get("/api/v1/published-posts").with(TestTokens.moderator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(useCase.capturedListBusinessId).isNull();
        assertThat(useCase.capturedIsKoc).isFalse();
    }

    @Test
    void list_business_truyenClaim() throws Exception {
        mockMvc.perform(get("/api/v1/published-posts").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].verificationFailureReason").value("POST_NOT_FOUND"));

        assertThat(useCase.capturedListBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedIsKoc).isFalse();
    }

    @Test
    void list_thieuClaim_tra403() throws Exception {
        mockMvc.perform(get("/api/v1/published-posts")
                        .with(TestTokens.businessWithoutTenantClaim()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"))
                .andExpect(jsonPath("$.message", containsString("business_profile_id")));
    }

    @Test
    void list_koc_truyenIsKocVaUserId() throws Exception {
        mockMvc.perform(get("/api/v1/published-posts").with(TestTokens.koc()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedIsKoc).isTrue();
        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void getById_business_truyenClaim() throws Exception {
        mockMvc.perform(get("/api/v1/published-posts/" + POST_ID)
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.post.getId().toString()))
                .andExpect(jsonPath("$.verificationFailureReason").value("POST_NOT_FOUND"));

        assertThat(useCase.capturedGetByIdBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedGetByIdPostId).isEqualTo(POST_ID);
    }

    // ===== BIZ-5 — final-verify sau chien dich =====

    @Test
    void finalVerify_business_tra200VaTruyenClaimKeyword() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/campaigns/" + CAMPAIGN_ID + "/final-verify")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keyword\":\"son kem\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checked").value(2))
                .andExpect(jsonPath("$.passed").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.skipped").value(0));

        assertThat(useCase.capturedFinalVerifyBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedFinalVerifyCampaignId).isEqualTo(CAMPAIGN_ID);
        assertThat(useCase.capturedFinalVerifyKeyword).isEqualTo("son kem");
    }

    @Test
    void finalVerify_admin_tra200KhongLocTenant() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/campaigns/" + CAMPAIGN_ID + "/final-verify")
                        .with(TestTokens.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checked").value(2));

        assertThat(useCase.capturedFinalVerifyBusinessId).isNull();
    }

    @Test
    void finalVerify_koc_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/campaigns/" + CAMPAIGN_ID + "/final-verify")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void finalVerify_thieuClaim_tra403() throws Exception {
        mockMvc.perform(post("/api/v1/published-posts/campaigns/" + CAMPAIGN_ID + "/final-verify")
                        .with(TestTokens.businessWithoutTenantClaim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    private static String complianceBody() {
        return """
                {"checks":[{"ruleType":"MANDATORY_HASHTAG","result":"PASS"}]}
                """.replace("\n", "");
    }

    /** Fake ghi nhan tham so controller truyen xuong de assert claim/tenant. */
    static class FakePostUseCase implements ManagePostUseCase {
        UUID capturedUserId;
        UUID capturedListBusinessId;
        UUID capturedGetByIdBusinessId;
        UUID capturedGetByIdPostId;
        UUID capturedRunCompliancePostId;
        UUID capturedFinalVerifyBusinessId;
        UUID capturedFinalVerifyCampaignId;
        String capturedFinalVerifyKeyword;
        boolean capturedIsKoc;
        PublishCommand capturedPublish;
        ConfirmPublishCommand capturedConfirm;
        List<CheckCommand> capturedChecks;

        final String productUrl = "https://shop.tiktok.com/view/product/123";
        final PublishedPost post;
        final List<PublishedPost> listResult = new ArrayList<>();
        final List<ComplianceCheck> checksResult = new ArrayList<>();

        FakePostUseCase() {
            post = PublishedPost.create(DRAFT_ID, CAMPAIGN_ID, BIZ_A, KOC_ID,
                    PlatformType.TIKTOK, null, NOW);
            post.markChecked(PostStatus.VERIFIED);
            post.markVerificationFailed(
                    com.influencer.content.core.domain.model.PermanentFailureReason.POST_NOT_FOUND,
                    NOW);
            listResult.add(post);
            checksResult.add(ComplianceCheck.create(post.getId(),
                    ComplianceRuleType.MANDATORY_HASHTAG,
                    com.influencer.content.core.domain.model.CheckResult.PASS, null, NOW));
        }

        @Override
        public PublishedPost publish(UUID callerUserId, PublishCommand command) {
            capturedUserId = callerUserId;
            capturedPublish = command;
            return post;
        }

        @Override
        public PublishedPost republish(UUID callerUserId, UUID postId, RepublishCommand command) {
            capturedUserId = callerUserId;
            capturedGetByIdPostId = postId;
            return post;
        }

        @Override
        public ConfirmPublishResult confirmPublish(UUID callerUserId, UUID postId,
                                                   ConfirmPublishCommand command) {
            capturedUserId = callerUserId;
            capturedConfirm = command;
            return new ConfirmPublishResult(post, productUrl);
        }

        @Override
        public List<ComplianceCheck> runComplianceCheck(UUID postId, List<CheckCommand> commands) {
            capturedRunCompliancePostId = postId;
            capturedChecks = commands;
            return checksResult;
        }

        @Override
        public List<PublishedPost> list(UUID businessId, UUID callerUserId, boolean isKoc,
                                        UUID campaignId) {
            capturedListBusinessId = businessId;
            capturedUserId = callerUserId;
            capturedIsKoc = isKoc;
            return listResult;
        }

        @Override
        public PublishedPost getById(UUID businessId, UUID callerUserId, boolean isKoc,
                                     UUID postId) {
            capturedGetByIdBusinessId = businessId;
            capturedUserId = callerUserId;
            capturedIsKoc = isKoc;
            capturedGetByIdPostId = postId;
            return post;
        }

        @Override
        public List<ComplianceCheck> checksOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                              UUID postId) {
            // controller compliance-checks truyen null/null/false — khong ghi nhan de
            // khong che dau businessId da chot o getById
            return checksResult;
        }

        @Override
        public java.util.List<com.influencer.content.core.domain.model.PostPerformanceSnapshot>
        performanceOf(UUID businessId, UUID callerUserId, boolean isKoc, UUID postId) {
            return java.util.List.of();
        }

        @Override
        public FinalVerifyResult finalVerifyCampaign(UUID businessId, UUID campaignId,
                                                     String keyword,
                                                     java.math.BigDecimal minEngagementRate) {
            capturedFinalVerifyBusinessId = businessId;
            capturedFinalVerifyCampaignId = campaignId;
            capturedFinalVerifyKeyword = keyword;
            return new FinalVerifyResult(2, 1, 1, 0);
        }

        @Override
        public ComplianceFlagResolution resolveFlag(UUID postId, ComplianceRuleType ruleType,
                                                     UUID moderatorId, FlagResolution resolution,
                                                     String reason) {
            return null;
        }
    }
}
