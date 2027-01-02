package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.GetCampaignPublishedPostMetricsUseCase;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.in.RefreshPostMetricsUseCase;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PermanentFailureReason;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishedPostMetrics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static com.influencer.content.api.web.RequestFixtures.chars;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu request đầu vào — /api/v1/published-posts (PublishedPostController). */
@WebMvcTest(controllers = PublishedPostController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class PublishedPostRequestValidationTest {

    private static final String URL = "/api/v1/published-posts";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ManagePostUseCase useCase;
    @MockitoBean
    private ComplianceFlagResolutionRepositoryPort flagResolutions;
    @MockitoBean
    private RefreshPostMetricsUseCase refreshPostMetrics;
    @MockitoBean
    private GetCampaignPublishedPostMetricsUseCase campaignMetrics;

    private final PublishedPost post = PublishedPost.create(ID, CAMPAIGN, BIZ, KOC, PlatformType.TIKTOK, null, NOW);
    private final PostPerformanceSnapshot snapshot =
            PostPerformanceSnapshot.createManualRefresh(ID, KOC, CAMPAIGN, 100, 10, 1, 1, NOW);

    @BeforeEach
    void stub() {
        when(useCase.publish(any(), any())).thenReturn(post);
        when(useCase.republish(any(), any(), any())).thenReturn(post);
        when(useCase.confirmPublish(any(), any(), any()))
                .thenReturn(new ManagePostUseCase.ConfirmPublishResult(post, "https://shop/p"));
        when(useCase.getById(any(), any(), anyBoolean(), any())).thenReturn(post);
        when(useCase.list(any(), any(), anyBoolean(), any(), any())).thenReturn(List.of(post));
        when(useCase.finalVerifyCampaign(any(), any(), any(), any()))
                .thenReturn(new ManagePostUseCase.FinalVerifyResult(3, 2, 1, 0));
        when(useCase.performanceOf(any(), any(), anyBoolean(), any())).thenReturn(List.of(snapshot));
        when(refreshPostMetrics.refresh(any(), any(), anyBoolean(), anyBoolean(), any())).thenReturn(snapshot);
        when(campaignMetrics.publishedPostMetrics(any(), any()))
                .thenReturn(List.of(new PublishedPostMetrics(post, 1, "NORMAL", "KOC1", "Koc")));
    }

    // ---------- POST / (publish) ----------

    @ParameterizedTest
    @ValueSource(strings = {"TIKTOK", "FACEBOOK", "YOUTUBE"})
    void publish_hopLe_tra201(String platform) throws Exception {
        mvc.perform(json(post(URL), "{\"draftId\":\"" + ID + "\",\"platform\":\"" + platform + "\"}").with(TestTokens.koc()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(post.getId().toString()));
        verify(useCase).publish(TestTokens.USER_ID, new ManagePostUseCase.PublishCommand(ID, PlatformType.valueOf(platform)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|draftId", "{}|platform",
            "{\"platform\":\"TIKTOK\"}|draftId",
            "{\"draftId\":null,\"platform\":\"TIKTOK\"}|draftId",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\"}|platform",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":\"\"}|platform",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":\"  \"}|platform",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":\"tiktok\"}|platform",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":\"INSTAGRAM\"}|platform",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":\"MYSPACE\"}|platform"
    })
    void publish_thieuHoacSaiEnum_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(URL), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.invalidField(field));
        verify(useCase, never()).publish(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"draftId\":\"abc\",\"platform\":\"TIKTOK\"}", "{\"draftId\":1,\"platform\":\"TIKTOK\"}",
            "{\"draftId\":\"00000000-0000-0000-0000-0000000000e1\",\"platform\":{}}", "{", ""})
    void publish_saiDinhDang_tra400Req002(String raw) throws Exception {
        mvc.perform(json(post(URL), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void publish_draftChuaDuyet_tra409_business_tra403_khongToken_tra401() throws Exception {
        String raw = "{\"draftId\":\"" + ID + "\",\"platform\":\"TIKTOK\"}";
        mvc.perform(json(post(URL), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(URL), raw)).andExpect(status().isUnauthorized());
        when(useCase.publish(any(), any())).thenThrow(new ConflictException("draft chưa APPROVED"));
        mvc.perform(json(post(URL), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    // ---------- POST /{id}/compliance-checks ----------

    @Test
    void compliance_hopLe_tra201() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"),
                        "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"PASS\"},"
                                + "{\"ruleType\":\"PROMO_LINK\",\"result\":\"FAIL\",\"flagReason\":\"thiếu link\"}]}")
                        .with(TestTokens.moderator()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(post.getId().toString()));
        verify(useCase).runComplianceCheck(ID, List.of(
                new ManagePostUseCase.CheckCommand(ComplianceRuleType.BRAND_TAG, CheckResult.PASS, null),
                new ManagePostUseCase.CheckCommand(ComplianceRuleType.PROMO_LINK, CheckResult.FAIL, "thiếu link")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"checks\":null}", "{\"checks\":[]}"})
    void compliance_checksThieuHoacRong_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.invalidField("checks"));
        verify(useCase, never()).runComplianceCheck(any(), anyList());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"checks\":[{\"ruleType\":\"KHONG_CO\",\"result\":\"PASS\"}]}",
            "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"MAYBE\"}]}",
            "{\"checks\":[{\"result\":\"PASS\"}]}",
            "{\"checks\":[{\"ruleType\":\"BRAND_TAG\"}]}",
            "{\"checks\":[{}]}"
    })
    void compliance_phanTuSaiHoacThieu_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.moderator()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void compliance_flagReasonQuaDai_tra400() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"),
                        "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"FAIL\",\"flagReason\":\"" + chars(2001) + "\"}]}")
                        .with(TestTokens.moderator()))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"checks\":\"BRAND_TAG\"}", "{\"checks\":{}}", "{\"checks\":[1]}", "{\"checks\":["})
    void compliance_saiKieu_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.malformed());
    }

    /** Số/boolean vào field String nằm trong phần tử list lồng → 400, không tự đổi thành chuỗi. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"FAIL\",\"flagReason\":123}]}",
            "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"FAIL\",\"flagReason\":1.5}]}",
            "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":true}]}"
    })
    void compliance_soHoacBoolVaoFieldChuoiLong_tra400Req002(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void compliance_quyen_koc403_business403_khongToken401() throws Exception {
        String raw = "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"PASS\"}]}";
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw)).andExpect(status().isUnauthorized());
    }

    @Test
    void compliance_idSai_khongThay() throws Exception {
        String raw = "{\"checks\":[{\"ruleType\":\"BRAND_TAG\",\"result\":\"PASS\"}]}";
        mvc.perform(json(post(URL + "/abc/compliance-checks"), raw).with(TestTokens.admin()))
                .andExpectAll(RequestFixtures.malformed());
        when(useCase.runComplianceCheck(any(), anyList())).thenThrow(new PostNotFoundException("x"));
        mvc.perform(json(post(URL + "/" + ID + "/compliance-checks"), raw).with(TestTokens.admin()))
                .andExpectAll(RequestFixtures.notFound());
    }

    // ---------- POST /{id}/flag-resolutions ----------

    @ParameterizedTest
    @ValueSource(strings = {"UPHELD", "OVERRULED"})
    void flag_hopLe_tra201(String resolution) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"),
                        "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"" + resolution + "\",\"reason\":\"ok\"}")
                        .with(TestTokens.moderator()))
                .andExpect(status().isCreated());
        verify(useCase).resolveFlag(ID, ComplianceRuleType.BRAND_TAG, TestTokens.USER_ID,
                FlagResolution.valueOf(resolution), "ok");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|ruleType", "{}|resolution", "{}|reason",
            "{\"ruleType\":\"X\",\"resolution\":\"UPHELD\",\"reason\":\"r\"}|ruleType",
            "{\"ruleType\":\"brand_tag\",\"resolution\":\"UPHELD\",\"reason\":\"r\"}|ruleType",
            "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"MAYBE\",\"reason\":\"r\"}|resolution",
            "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"\",\"reason\":\"r\"}|resolution",
            "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"UPHELD\",\"reason\":\"  \"}|reason",
            "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"UPHELD\",\"reason\":null}|reason"
    })
    void flag_thieuHoacSai_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.invalidField(field));
    }

    @Test
    void flag_reason2000ok_2001loi() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"),
                "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"UPHELD\",\"reason\":\"" + chars(2000) + "\"}")
                .with(TestTokens.moderator())).andExpect(status().isCreated());
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"),
                "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"UPHELD\",\"reason\":\"" + chars(2001) + "\"}")
                .with(TestTokens.moderator())).andExpectAll(RequestFixtures.invalidField("reason"));
    }

    @Test
    void flag_khongCoCo_tra409_koc_tra403_jsonHong_tra400() throws Exception {
        String raw = "{\"ruleType\":\"BRAND_TAG\",\"resolution\":\"UPHELD\",\"reason\":\"r\"}";
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"), "{\"ruleType\":").with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.malformed());
        when(useCase.resolveFlag(any(), any(), any(), any(), any())).thenThrow(new ConflictException("không có cờ"));
        mvc.perform(json(post(URL + "/" + ID + "/flag-resolutions"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.conflict());
    }

    // ---------- POST /{id}/confirm-publish ----------

    @Test
    void confirm_hopLe_tra200() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), "{\"postUrl\":\"https://www.tiktok.com/@a/video/1\"}")
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(post.getId().toString()));
        verify(useCase).confirmPublish(TestTokens.USER_ID, ID,
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@a/video/1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"postUrl\":null}", "{\"postUrl\":\"\"}", "{\"postUrl\":\"   \"}"})
    void confirm_thieuPostUrl_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.invalidField("postUrl"));
    }

    @Test
    void confirm_postUrl500ok_501loi() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), "{\"postUrl\":\"" + chars(500) + "\"}")
                .with(TestTokens.koc())).andExpect(status().isOk());
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), "{\"postUrl\":\"" + chars(501) + "\"}")
                .with(TestTokens.koc())).andExpectAll(RequestFixtures.invalidField("postUrl"));
    }

    @Test
    void confirm_urlSaiNenTang_tra400Req003_khongPhaiChu_tra422_tamLoi_tra503() throws Exception {
        String raw = "{\"postUrl\":\"https://evil.example/x\"}";
        when(useCase.confirmPublish(any(), any(), any())).thenThrow(new BadRequestException("URL không phải TikTok"));
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
        doThrow(new OwnershipVerificationException(PermanentFailureReason.POST_NOT_FOUND, "không phải bài của KOC"))
                .when(useCase).confirmPublish(any(), any(), any());
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), raw).with(TestTokens.koc()))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CNT_004"));
        doThrow(new VerificationTemporarilyUnavailableException("TikTok lỗi", null))
                .when(useCase).confirmPublish(any(), any(), any());
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), raw).with(TestTokens.koc()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SYS_002"));
    }

    @Test
    void confirm_jsonHong_idSai_business() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), "{\"postUrl\":1").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(post(URL + "/abc/confirm-publish"), "{\"postUrl\":\"x\"}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(post(URL + "/" + ID + "/confirm-publish"), "{\"postUrl\":\"x\"}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- PUT /{id}/republish ----------

    @Test
    void republish_hopLe_idSai_saiTrangThai_business() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/republish").with(TestTokens.koc())).andExpect(status().isOk());
        mvc.perform(put(URL + "/abc/republish").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(put(URL + "/" + ID + "/republish").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        when(useCase.republish(any(), any(), any())).thenThrow(new ConflictException("không INVALID"));
        mvc.perform(put(URL + "/" + ID + "/republish").with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    // ---------- POST /campaigns/{campaignId}/final-verify ----------

    @Test
    void finalVerify_khongBody_tra200() throws Exception {
        mvc.perform(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checked").value(3))
                .andExpect(jsonPath("$.passed").value(2));
        verify(useCase).finalVerifyCampaign(eq(BIZ), eq(CAMPAIGN), isNull(), isNull());
    }

    @Test
    void finalVerify_coBody_truyenXuong() throws Exception {
        mvc.perform(json(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify"),
                        "{\"keyword\":\"son\",\"minEngagementRate\":2.5}").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        verify(useCase).finalVerifyCampaign(BIZ, CAMPAIGN, "son", new BigDecimal("2.5"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"minEngagementRate\":\"abc\"}", "{\"minEngagementRate\":true}",
            "{\"minEngagementRate\":[]}", "{\"keyword\":{}}", "{\"keyword\":"})
    void finalVerify_saiKieu_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "100.01", "1e9"})
    void finalVerify_minRateNgoaiKhoang_useCaseTuChoi_tra400(String rate) throws Exception {
        when(useCase.finalVerifyCampaign(any(), any(), any(), any()))
                .thenThrow(new BadRequestException("minEngagementRate phải trong khoảng 0..100"));
        mvc.perform(json(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify"), "{\"minEngagementRate\":" + rate + "}")
                .with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void finalVerify_quyenVaCampaignIdSai() throws Exception {
        mvc.perform(post(URL + "/campaigns/abc/final-verify").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(URL + "/campaigns/" + CAMPAIGN + "/final-verify")).andExpect(status().isUnauthorized());
    }

    // ---------- GET /{id}/performance, POST /{id}/refresh-metrics ----------

    @Test
    void performance_hopLe_idSai_khongThay() throws Exception {
        mvc.perform(get(URL + "/" + ID + "/performance").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(URL + "/x/performance").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(useCase.performanceOf(any(), any(), anyBoolean(), any())).thenThrow(new PostNotFoundException("x"));
        mvc.perform(get(URL + "/" + ID + "/performance").with(TestTokens.moderator())).andExpectAll(RequestFixtures.notFound());
        mvc.perform(get(URL + "/" + ID + "/performance")).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshMetrics_hopLe_cooldown_idSai() throws Exception {
        mvc.perform(post(URL + "/" + ID + "/refresh-metrics").with(TestTokens.koc())).andExpect(status().isOk());
        verify(refreshPostMetrics).refresh(TestTokens.USER_ID, null, true, false, ID);
        mvc.perform(post(URL + "/1/refresh-metrics").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(refreshPostMetrics.refresh(any(), any(), anyBoolean(), anyBoolean(), any()))
                .thenThrow(new ConflictException("cooldown 60s"));
        mvc.perform(post(URL + "/" + ID + "/refresh-metrics").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.conflict());
    }

    // ---------- GET /campaigns/{id}/published-posts-with-metrics ----------

    @Test
    void campaignMetrics_hopLe_quyen_idSai() throws Exception {
        mvc.perform(get(URL + "/campaigns/" + CAMPAIGN + "/published-posts-with-metrics").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        verify(campaignMetrics).publishedPostMetrics(BIZ, CAMPAIGN);
        mvc.perform(get(URL + "/campaigns/abc/published-posts-with-metrics").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(URL + "/campaigns/" + CAMPAIGN + "/published-posts-with-metrics").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
        when(campaignMetrics.publishedPostMetrics(any(), any())).thenThrow(new OperationNotPermittedException("campaign khác"));
        mvc.perform(get(URL + "/campaigns/" + CAMPAIGN + "/published-posts-with-metrics").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- GET / và GET /{id} ----------

    @Test
    void list_hopLe_truyenQuery() throws Exception {
        mvc.perform(get(URL).param("campaignId", CAMPAIGN.toString()).param("taskId", ID.toString()).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        verify(useCase).list(BIZ, TestTokens.USER_ID, false, CAMPAIGN, ID);
    }

    @ParameterizedTest
    @CsvSource({"campaignId,abc", "taskId,123", "campaignId,''"})
    void list_querySai_tra400(String name, String value) throws Exception {
        if (value.isEmpty()) {
            // campaignId rỗng → Spring coi như không truyền (null) → 200
            mvc.perform(get(URL).param(name, value).with(TestTokens.business(BIZ))).andExpect(status().isOk());
            return;
        }
        mvc.perform(get(URL).param(name, value).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void getById_hopLe_idSai_khongThay_khongToken() throws Exception {
        mvc.perform(get(URL + "/" + ID).with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(post.getId().toString()));
        mvc.perform(get(URL + "/abc").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(URL + "/" + ID)).andExpect(status().isUnauthorized());
        when(useCase.getById(any(), any(), anyBoolean(), any())).thenThrow(new PostNotFoundException("x"));
        mvc.perform(get(URL + "/" + ID).with(TestTokens.koc())).andExpectAll(RequestFixtures.notFound());
    }
}
