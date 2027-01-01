package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.AuditEngagementUseCase;
import com.influencer.content.core.application.port.in.FetchPostCommentsUseCase;
import com.influencer.content.core.application.port.out.EngagementRuleAuditStore;
import com.influencer.content.core.application.port.out.YouTubeAnalyticsCachePort;
import com.influencer.content.core.application.service.EngagementRuleAuditService;
import com.influencer.content.core.application.service.YouTubeAnalyticsService;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.service.EngagementRuleConfig;
import com.influencer.content.core.domain.service.EngagementSignalRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dữ liệu request đầu vào — tài nguyên con của bài đăng:
 * /published-posts/{id}/comments, /engagement-audit, /youtube-analytics.
 * (Chỉ kiểm input/quyền/mapping lỗi; không kiểm nội dung AI.)
 */
@WebMvcTest(controllers = {PostCommentController.class, PostEngagementAuditController.class,
        YouTubeAnalyticsController.class})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class PostInsightsRequestValidationTest {

    private static final String BASE = "/api/v1/published-posts/";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final java.util.UUID ASSESSMENT = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000a9");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FetchPostCommentsUseCase comments;
    @MockitoBean
    private AuditEngagementUseCase audits;
    @MockitoBean
    private EngagementRuleAuditService rules;
    @MockitoBean
    private YouTubeAnalyticsService analytics;

    private final EngagementRuleAuditStore.Audit audit = new EngagementRuleAuditStore.Audit(ASSESSMENT, ID, NOW,
            new EngagementRuleAuditStore.Evidence(EngagementRuleConfig.CURRENT,
                    new EngagementSignalRules.Result("signals-v2", List.of(), null, 0), List.of(), List.of()),
            "tóm tắt", "DONE", null);

    @BeforeEach
    void stub() {
        when(comments.fetch(any(), any(), anyBoolean(), anyBoolean(), any()))
                .thenReturn(new FetchPostCommentsUseCase.View(false, false, null, List.of(), "NOT_CONFIGURED"));
        when(audits.latest(any(), any(), anyBoolean(), anyBoolean(), any())).thenReturn(new AuditEngagementUseCase.View(null));
        when(rules.latest(any(), anyBoolean(), any())).thenReturn(Optional.empty());
        when(rules.start(any(), anyBoolean(), any())).thenReturn(audit);
        when(rules.review(any(), anyBoolean(), any(), any(), any())).thenReturn(audit);
        when(analytics.get(any(), any(), anyBoolean(), any(), anyBoolean()))
                .thenReturn(new YouTubeAnalyticsCachePort.Snapshot(List.of(), NOW, null));
    }

    // ---------- GET /{id}/comments ----------

    @Test
    void comments_hopLe_tra200ChuaCauHinh() throws Exception {
        mvc.perform(get(BASE + ID + "/comments").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value("NOT_CONFIGURED"));
        verify(comments).fetch(TestTokens.USER_ID, null, true, false, ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void comments_idSai_tra400(String id) throws Exception {
        mvc.perform(get(BASE + id + "/comments").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void comments_khongToken401_thieuClaim403_khongThay404_khongQuyen403() throws Exception {
        mvc.perform(get(BASE + ID + "/comments")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + ID + "/comments").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        when(comments.fetch(any(), any(), anyBoolean(), anyBoolean(), any())).thenThrow(new PostNotFoundException("x"));
        mvc.perform(get(BASE + ID + "/comments").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void comments_khongPhaiChuBai_tra403() throws Exception {
        when(comments.fetch(any(), any(), anyBoolean(), anyBoolean(), any()))
                .thenThrow(new OperationNotPermittedException("không phải chủ bài"));
        mvc.perform(get(BASE + ID + "/comments").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- /{id}/engagement-audit ----------

    @Test
    void auditLatest_chuaCo_tra204() throws Exception {
        mvc.perform(get(BASE + ID + "/engagement-audit").with(TestTokens.koc())).andExpect(status().isNoContent());
        verify(rules, never()).latest(any(), anyBoolean(), any());
    }

    @Test
    void auditLatest_businessCoRules_tra200() throws Exception {
        when(rules.latest(any(), anyBoolean(), any())).thenReturn(Optional.of(audit));
        mvc.perform(get(BASE + ID + "/engagement-audit").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assessmentId").value(ASSESSMENT.toString()));
        verify(rules).latest(BIZ, false, ID);
    }

    @Test
    void auditLatest_idSai_khongToken() throws Exception {
        mvc.perform(get(BASE + "abc/engagement-audit").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(BASE + ID + "/engagement-audit")).andExpect(status().isUnauthorized());
    }

    @Test
    void auditStart_hopLe_tra202() throws Exception {
        mvc.perform(post(BASE + ID + "/engagement-audit").with(TestTokens.moderator()))
                .andExpect(status().isAccepted());
        verify(rules).start(null, true, ID);
    }

    @Test
    void auditStart_koc403_idSai400_throttle409() throws Exception {
        mvc.perform(post(BASE + ID + "/engagement-audit").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(BASE + "1/engagement-audit").with(TestTokens.admin())).andExpectAll(RequestFixtures.malformed());
        when(rules.start(any(), anyBoolean(), any())).thenThrow(new ConflictException("throttle 1 giờ"));
        mvc.perform(post(BASE + ID + "/engagement-audit").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void auditReview_hopLe_tra200() throws Exception {
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), "{\"reason\":\"hợp lệ\"}")
                        .with(TestTokens.moderator()))
                .andExpect(status().isOk());
        verify(rules).review(TestTokens.USER_ID, true, ID, ASSESSMENT, "hợp lệ");
    }

    @Test
    void auditReview_khongBody_tra400() throws Exception {
        mvc.perform(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review").contentType(MediaType.APPLICATION_JSON)
                .with(TestTokens.moderator())).andExpectAll(RequestFixtures.malformed());
        verify(rules, never()).review(any(), anyBoolean(), any(), any(), any());
    }

    @Test
    void auditReview_bodyRong_reasonNull_truyenXuongUseCase() throws Exception {
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), "{}")
                .with(TestTokens.moderator())).andExpect(status().isOk());
        verify(rules).review(eq(TestTokens.USER_ID), eq(true), eq(ID), eq(ASSESSMENT), isNull());
    }

    @Test
    void auditReview_reasonRong_useCaseTuChoi_tra400() throws Exception {
        when(rules.review(any(), anyBoolean(), any(), any(), any())).thenThrow(new BadRequestException("reason bắt buộc"));
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), "{\"reason\":\"\"}")
                .with(TestTokens.moderator())).andExpectAll(RequestFixtures.domainBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"reason\":", "{\"reason\":{}}", "[]"})
    void auditReview_jsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), raw)
                .with(TestTokens.moderator())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void auditReview_assessmentIdSai400_admin403_khongToken401() throws Exception {
        mvc.perform(json(post(BASE + ID + "/engagement-audit/abc/review"), "{\"reason\":\"x\"}")
                .with(TestTokens.moderator())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), "{\"reason\":\"x\"}")
                .with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(BASE + ID + "/engagement-audit/" + ASSESSMENT + "/review"), "{\"reason\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- /{postId}/youtube-analytics ----------

    @Test
    void youtubeAnalytics_get_refresh_hopLe() throws Exception {
        mvc.perform(get(BASE + ID + "/youtube-analytics").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows").isArray());
        verify(analytics).get(BIZ, TestTokens.USER_ID, false, ID, false);
        mvc.perform(post(BASE + ID + "/youtube-analytics/refresh").with(TestTokens.koc())).andExpect(status().isOk());
        verify(analytics).get(null, TestTokens.USER_ID, true, ID, true);
    }

    @Test
    void youtubeAnalytics_idSai400_khongToken401_thieuClaim403_khongThay404() throws Exception {
        mvc.perform(get(BASE + "abc/youtube-analytics").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(BASE + "abc/youtube-analytics/refresh").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(BASE + ID + "/youtube-analytics")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + ID + "/youtube-analytics").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        when(analytics.get(any(), any(), anyBoolean(), any(), anyBoolean())).thenThrow(new PostNotFoundException("x"));
        mvc.perform(get(BASE + ID + "/youtube-analytics").with(TestTokens.koc())).andExpectAll(RequestFixtures.notFound());
    }
}
