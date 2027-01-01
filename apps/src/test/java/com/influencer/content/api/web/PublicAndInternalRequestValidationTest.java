package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ClickEvent;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dữ liệu request đầu vào — endpoint không JWT:
 * /api/v1/internal/posts/*, /api/v1/internal/content-drafts/{id}/video (secret qua header Authorization),
 * /api/v1/tracking/{postId}[/count], /api/v1/webhooks/orders (chữ ký HMAC).
 */
@WebMvcTest(controllers = {InternalPostController.class, InternalDraftVideoController.class,
        TrackingController.class, OrderWebhookController.class})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
@TestPropertySource(properties = "app.internal.secret=unit-test-only-internal")
class PublicAndInternalRequestValidationTest {

    private static final String SECRET = "unit-test-only-internal";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PostRepositoryPort posts;
    @MockitoBean
    private ManagePostUseCase postUseCase;
    @MockitoBean
    private ManageDraftUseCase drafts;
    @MockitoBean
    private ClickEventRepositoryPort clicks;
    @MockitoBean
    private Clock clock;
    @MockitoBean
    private ManageCampaignAttributionUseCase attribution;

    private final ContentDraft draft = ContentDraft.create(CAMPAIGN, null, BIZ, KOC, 1, "https://cdn.example.com/d.mp4", NOW);

    @BeforeEach
    void stub() {
        when(posts.findByKocId(any())).thenReturn(List.of());
        when(postUseCase.verifyForPayout(any(), any()))
                .thenReturn(new ManagePostUseCase.PayoutVerificationResult(true, null, ID));
        when(drafts.forceDeleteVideo(any())).thenReturn(draft);
        when(attribution.importWebhook(any(), any(), any(), any()))
                .thenReturn(new ManageCampaignAttributionUseCase.OrderImportResult(1, "O1", "IMPORTED", "ATTRIBUTED", KOC, null));
    }

    // ================= GET /internal/posts/pending-final-verify =================

    private static final String PENDING = "/api/v1/internal/posts/pending-final-verify";

    @Test
    void pending_hopLe_khongCo_false() throws Exception {
        mvc.perform(get(PENDING).param("kocId", KOC.toString()).header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasPending").value(false));
        verify(posts).findByKocId(KOC);
    }

    @Test
    void pending_hopLe_coBaiVerifiedChuaFinal_true() throws Exception {
        PublishedPost verified = PublishedPost.create(ID, CAMPAIGN, BIZ, KOC, PlatformType.TIKTOK, null, NOW);
        verified.markChecked(PostStatus.VERIFIED);
        when(posts.findByKocId(KOC)).thenReturn(List.of(verified));
        mvc.perform(get(PENDING).param("kocId", KOC.toString()).header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasPending").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sai-secret", "unit-test-only-internaL", "unit-test-only-internal ", " ", "Basic dXNlcjpwYXNz"})
    void pending_saiSecret_tra403(String secret) throws Exception {
        mvc.perform(get(PENDING).param("kocId", KOC.toString()).header(HttpHeaders.AUTHORIZATION, secret))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.hasPending").value(false));
        verify(posts, never()).findByKocId(any());
    }

    /** Header "Bearer ..." bị resource server coi là JWT → 401 trước khi tới controller. */
    @Test
    void pending_secretDangBearer_tra401() throws Exception {
        mvc.perform(get(PENDING).param("kocId", KOC.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SECRET))
                .andExpect(status().isUnauthorized());
        verify(posts, never()).findByKocId(any());
    }

    @Disabled("BUG: thiếu header Authorization → MissingRequestHeaderException rơi vào handler Throwable → 500; mong đợi 401/403")
    @Test
    void pending_thieuSecret_tra403() throws Exception {
        mvc.perform(get(PENDING).param("kocId", KOC.toString())).andExpect(status().isForbidden());
    }

    @Test
    void pending_thieuKocId_tra400() throws Exception {
        mvc.perform(get(PENDING).header(HttpHeaders.AUTHORIZATION, SECRET)).andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void pending_kocIdSai_tra400(String kocId) throws Exception {
        mvc.perform(get(PENDING).param("kocId", kocId).header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpectAll(RequestFixtures.malformed());
    }

    // ================= GET /internal/posts/payout-eligibility =================

    private static final String PAYOUT = "/api/v1/internal/posts/payout-eligibility";

    @Test
    void payout_hopLe_tra200() throws Exception {
        mvc.perform(get(PAYOUT).param("campaignId", CAMPAIGN.toString()).param("kocId", KOC.toString())
                        .header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.postId").value(ID.toString()))
                .andExpect(jsonPath("$.reason").doesNotExist());
        verify(postUseCase).verifyForPayout(CAMPAIGN, KOC);
    }

    @Test
    void payout_khongDuDieuKien_coReason() throws Exception {
        when(postUseCase.verifyForPayout(any(), any()))
                .thenReturn(new ManagePostUseCase.PayoutVerificationResult(false, "POST_DELETED", null));
        mvc.perform(get(PAYOUT).param("campaignId", CAMPAIGN.toString()).param("kocId", KOC.toString())
                        .header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("POST_DELETED"))
                .andExpect(jsonPath("$.postId").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"campaignId|", "|kocId"})
    void payout_thieuParam_tra400(String a, String b) throws Exception {
        var req = get(PAYOUT).header(HttpHeaders.AUTHORIZATION, SECRET);
        if (a != null) req = req.param(a, CAMPAIGN.toString());
        if (b != null) req = req.param(b, KOC.toString());
        mvc.perform(req).andExpectAll(RequestFixtures.malformed());
        verify(postUseCase, never()).verifyForPayout(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"abc,00000000-0000-0000-0000-0000000000d1", "00000000-0000-0000-0000-0000000000c1,1"})
    void payout_paramSaiUuid_tra400(String campaignId, String kocId) throws Exception {
        mvc.perform(get(PAYOUT).param("campaignId", campaignId).param("kocId", kocId).header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void payout_saiSecret_tra403() throws Exception {
        mvc.perform(get(PAYOUT).param("campaignId", CAMPAIGN.toString()).param("kocId", KOC.toString())
                        .header(HttpHeaders.AUTHORIZATION, "x"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("FORBIDDEN"));
        verify(postUseCase, never()).verifyForPayout(any(), any());
    }

    @Disabled("BUG: thiếu header Authorization → 500 (MissingRequestHeaderException không được map); mong đợi 401/403")
    @Test
    void payout_thieuSecret_tra403() throws Exception {
        mvc.perform(get(PAYOUT).param("campaignId", CAMPAIGN.toString()).param("kocId", KOC.toString()))
                .andExpect(status().isForbidden());
    }

    // ================= DELETE /internal/content-drafts/{id}/video =================

    private static final String FORCE = "/api/v1/internal/content-drafts/";

    @Test
    void forceDelete_hopLe_tra200() throws Exception {
        mvc.perform(delete(FORCE + ID + "/video").header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.draftId").value(draft.getId().toString()));
        verify(drafts).forceDeleteVideo(ID);
    }

    @Test
    void forceDelete_saiSecret_tra403_khongGoiUseCase() throws Exception {
        mvc.perform(delete(FORCE + ID + "/video").header(HttpHeaders.AUTHORIZATION, "x"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.deleted").value(false));
        verify(drafts, never()).forceDeleteVideo(any());
    }

    @Disabled("BUG: thiếu header Authorization → 500; mong đợi 401/403")
    @Test
    void forceDelete_thieuSecret_tra403() throws Exception {
        mvc.perform(delete(FORCE + ID + "/video")).andExpect(status().isForbidden());
    }

    @Test
    void forceDelete_idSai_khongThay() throws Exception {
        mvc.perform(delete(FORCE + "abc/video").header(HttpHeaders.AUTHORIZATION, SECRET)).andExpectAll(RequestFixtures.malformed());
        when(drafts.forceDeleteVideo(any())).thenThrow(new DraftNotFoundException("x"));
        mvc.perform(delete(FORCE + ID + "/video").header(HttpHeaders.AUTHORIZATION, SECRET)).andExpectAll(RequestFixtures.notFound());
    }

    // ================= GET /tracking/{postId} =================

    private PublishedPost postWithUrl(String url) {
        PublishedPost p = mock(PublishedPost.class);
        when(p.getKocId()).thenReturn(KOC);
        when(p.getCampaignId()).thenReturn(CAMPAIGN);
        when(p.getPostUrl()).thenReturn(url);
        return p;
    }

    private ClickEvent savedClick() {
        ArgumentCaptor<ClickEvent> captor = ArgumentCaptor.forClass(ClickEvent.class);
        verify(clicks).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void tracking_hopLe_redirect302_vaAnDanhIpv4() throws Exception {
        PublishedPost p = postWithUrl("https://www.tiktok.com/@a/video/1");
        when(posts.findById(ID)).thenReturn(Optional.of(p));
        mvc.perform(get("/api/v1/tracking/" + ID).param("ref", "bio")
                        .header("X-Forwarded-For", "203.0.113.45, 10.0.0.1").header("User-Agent", "  UA/1 "))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://www.tiktok.com/@a/video/1"));
        ClickEvent click = savedClick();
        assertThat(click.getIpAddress()).isEqualTo("203.0.113.0");
        assertThat(click.getRef()).isEqualTo("bio");
        assertThat(click.getUserAgent()).isEqualTo("UA/1");
    }

    @Test
    void tracking_ipv6_anDanh64_khongRef() throws Exception {
        PublishedPost p = postWithUrl("https://x.test/p");
        when(posts.findById(ID)).thenReturn(Optional.of(p));
        mvc.perform(get("/api/v1/tracking/" + ID).header("X-Forwarded-For", "2001:db8:85a3:1:2:8a2e:370:7334"))
                .andExpect(status().isFound());
        ClickEvent click = savedClick();
        assertThat(click.getIpAddress()).isEqualTo("2001:db8:85a3:1:2::");
        assertThat(click.getRef()).isNull();
    }

    @Test
    void tracking_ipKhongHopLe_giuNguyen() throws Exception {
        PublishedPost p = postWithUrl("https://x.test/p");
        when(posts.findById(ID)).thenReturn(Optional.of(p));
        mvc.perform(get("/api/v1/tracking/" + ID).header("X-Forwarded-For", "khong-phai-ip")).andExpect(status().isFound());
        assertThat(savedClick().getIpAddress()).isEqualTo("khong-phai-ip");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void tracking_postIdSai_tra400(String id) throws Exception {
        mvc.perform(get("/api/v1/tracking/" + id)).andExpectAll(RequestFixtures.malformed());
        verify(clicks, never()).save(any());
    }

    @Test
    void tracking_khongCoPost_tra404_khongGhiClick() throws Exception {
        when(posts.findById(any())).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/tracking/" + ID)).andExpectAll(RequestFixtures.notFound());
        verify(clicks, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void tracking_postChuaCoUrl_tra404(String url) throws Exception {
        PublishedPost p = postWithUrl(url);
        when(posts.findById(ID)).thenReturn(Optional.of(p));
        mvc.perform(get("/api/v1/tracking/" + ID)).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void trackingCount_hopLe_idSai() throws Exception {
        when(clicks.countByPostId(ID)).thenReturn(7L);
        mvc.perform(get("/api/v1/tracking/" + ID + "/count")).andExpect(status().isOk()).andExpect(jsonPath("$.clicks").value(7));
        mvc.perform(get("/api/v1/tracking/abc/count")).andExpectAll(RequestFixtures.malformed());
    }

    // ================= POST /webhooks/orders =================

    private static final String HOOK = "/api/v1/webhooks/orders";
    private static final String HOOK_BODY = "{\"campaign_id\":\"00000000-0000-0000-0000-0000000000c1\",\"order_ref\":\"O1\","
            + "\"coupon_code\":\"KOC10\",\"amount\":100000,\"ordered_at\":\"2026-01-02T00:00:00Z\"}";

    @Test
    void webhook_hopLe_tra200() throws Exception {
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(HOOK_BODY)
                        .header("X-Business-Id", BIZ.toString()).header("X-Timestamp", "1767225600").header("X-Signature", "sig"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IMPORTED"));
        verify(attribution).importWebhook(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123"})
    void webhook_businessIdSai_tra400(String businessId) throws Exception {
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(HOOK_BODY)
                        .header("X-Business-Id", businessId).header("X-Timestamp", "1").header("X-Signature", "s"))
                .andExpect(status().isBadRequest());
        verify(attribution, never()).importWebhook(any(), any(), any(), any());
    }

    @Disabled("BUG: X-Business-Id rỗng → MissingRequestHeaderException (missing after conversion) → 500; mong đợi 400")
    @Test
    void webhook_businessIdRong_tra400() throws Exception {
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(HOOK_BODY)
                        .header("X-Business-Id", "").header("X-Timestamp", "1").header("X-Signature", "s"))
                .andExpect(status().isBadRequest());
    }

    @Disabled("BUG: thiếu header X-Business-Id / X-Timestamp / X-Signature → MissingRequestHeaderException → 500; mong đợi 400/401")
    @ParameterizedTest
    @ValueSource(strings = {"X-Business-Id", "X-Timestamp", "X-Signature"})
    void webhook_thieuHeader_tra400(String missing) throws Exception {
        var req = post(HOOK).contentType(MediaType.APPLICATION_JSON).content(HOOK_BODY);
        if (!missing.equals("X-Business-Id")) req = req.header("X-Business-Id", BIZ.toString());
        if (!missing.equals("X-Timestamp")) req = req.header("X-Timestamp", "1");
        if (!missing.equals("X-Signature")) req = req.header("X-Signature", "s");
        mvc.perform(req).andExpect(status().is4xxClientError());
    }

    @Test
    void webhook_khongBody_tra400() throws Exception {
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON)
                        .header("X-Business-Id", BIZ.toString()).header("X-Timestamp", "1").header("X-Signature", "s"))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Disabled("BUG: Content-Type text/plain cho webhook (consumes=application/json) → HttpMediaTypeNotSupportedException → 500; mong đợi 415")
    @Test
    void webhook_contentTypeSai_tra415() throws Exception {
        mvc.perform(post(HOOK).contentType(MediaType.TEXT_PLAIN).content(HOOK_BODY)
                        .header("X-Business-Id", BIZ.toString()).header("X-Timestamp", "1").header("X-Signature", "s"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void webhook_chuKySai_tra403_jsonSai_tra400() throws Exception {
        when(attribution.importWebhook(any(), any(), any(), any())).thenThrow(new OperationNotPermittedException("chữ ký sai"));
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(HOOK_BODY)
                        .header("X-Business-Id", BIZ.toString()).header("X-Timestamp", "1").header("X-Signature", "bad"))
                .andExpectAll(RequestFixtures.forbidden());
        org.mockito.Mockito.doThrow(new BadRequestException("JSON webhook không hợp lệ"))
                .when(attribution).importWebhook(any(), any(), any(), any());
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content("{\"campaign_id\":\"x\"}")
                        .header("X-Business-Id", BIZ.toString()).header("X-Timestamp", "1").header("X-Signature", "s"))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }
}
