package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import com.influencer.content.core.application.port.in.ReplaceDraftFileUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.TikTokAttemptPort;
import com.influencer.content.core.application.port.out.TikTokDirectPostPort;
import com.influencer.content.core.application.port.out.YouTubeGatewayPort;
import com.influencer.content.core.application.port.out.YouTubeQueuePort;
import com.influencer.content.core.application.service.TikTokDirectPostService;
import com.influencer.content.core.application.service.YouTubePublishingService;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static com.influencer.content.api.web.RequestFixtures.chars;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dữ liệu request đầu vào — các endpoint con của bản nháp:
 * /{id}/file, /{id}/video-retention-hold, /{id}/tiktok-post, /{id}/youtube-post, /{id}/ai-review (chỉ input),
 * /{id}/tiktok-media-ticket và /api/v1/tiktok-media/{ticket}.
 */
@WebMvcTest(controllers = {DraftFileController.class, DraftVideoRetentionController.class,
        TikTokDirectPostController.class, YouTubePublishingController.class, DraftAiReviewController.class,
        TikTokMediaController.class})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
// TikTokMediaController implements interface → thiếu AopAutoConfiguration thì method security tạo JDK proxy
// và slice không đăng ký được mapping; bật proxyTargetClass như khi chạy app thật.
@ImportAutoConfiguration(AopAutoConfiguration.class)
@TestPropertySource(properties = {
        "app.tiktok-media.signing-key=unit-test-only-signing-key-0123456789",
        "app.tiktok-media.public-prefix=https://media.example.test/t/"})
class DraftPublishingRequestValidationTest {

    private static final String D = "/api/v1/content-drafts/";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID FILE_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f9");
    private static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-0000000000ac");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ReplaceDraftFileUseCase replaceFile;
    @MockitoBean
    private ManageDraftVideoRetentionUseCase retention;
    @MockitoBean
    private TikTokDirectPostService tiktok;
    @MockitoBean
    private YouTubePublishingService youtube;
    @MockitoBean
    private DraftAiReviewUseCase aiReview;
    @MockitoBean
    private ManageDraftUseCase drafts;
    @MockitoBean
    private CampaignAgreementPort agreements;
    @MockitoBean
    private KocResolvePort kocs;
    @MockitoBean
    private com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard;

    private final ContentDraft draft = ContentDraft.create(CAMPAIGN, null, BIZ, KOC, 1, "https://cdn.example.com/d.mp4", NOW);
    private final TikTokAttemptPort.Attempt attempt =
            new TikTokAttemptPort.Attempt(ID, ID, CAMPAIGN, KOC, ACCOUNT, "SUBMITTED", "p1", NOW, NOW);
    private final YouTubeQueuePort.Job job = new YouTubeQueuePort.Job(ID, ID, CAMPAIGN, TestTokens.USER_ID, KOC, ACCOUNT,
            null, null, 10, "fp", "QUEUED", "https://upload.secret", 0, null, 0, NOW, null, null, NOW, NOW);

    @BeforeEach
    void stub() {
        when(replaceFile.replaceFile(any(), any(), any())).thenReturn(draft);
        when(retention.placeLegalHold(any(), any(), any(), any())).thenReturn(draft);
        when(retention.clearLegalHold(any(), any())).thenReturn(draft);
        when(tiktok.findAttempt(any(), any())).thenReturn(Optional.of(attempt));
        when(tiktok.start(any(), any(), any(), any(), any(), any())).thenReturn(attempt);
        when(youtube.find(any(), any())).thenReturn(Optional.of(job));
        when(youtube.start(any(), any(), any(), any())).thenReturn(job);
        when(youtube.retry(any(), any())).thenReturn(job);
        when(aiReview.start(any(), anyBoolean(), any())).thenReturn(new DraftAiReviewUseCase.View(null, 0, 3));
        when(aiReview.latest(any(), any(), anyBoolean(), any())).thenReturn(new DraftAiReviewUseCase.View(null, 1, 3));
    }

    // ================= PUT /{id}/file =================

    @Test
    void replaceFile_hopLe_tra200() throws Exception {
        mvc.perform(json(put(D + ID + "/file"), "{\"fileId\":\"" + FILE_ID + "\"}").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(draft.getId().toString()));
        verify(replaceFile).replaceFile(TestTokens.USER_ID, ID, FILE_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"fileId\":null}"})
    void replaceFile_thieuFileId_tra400(String raw) throws Exception {
        mvc.perform(json(put(D + ID + "/file"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.invalidField("fileId"));
        verify(replaceFile, never()).replaceFile(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"fileId\":\"abc\"}", "{\"fileId\":123}", "{\"fileId\":", ""})
    void replaceFile_saiDinhDang_tra400(String raw) throws Exception {
        mvc.perform(json(put(D + ID + "/file"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void replaceFile_idSai_quyen_domain() throws Exception {
        String raw = "{\"fileId\":\"" + FILE_ID + "\"}";
        mvc.perform(json(put(D + "abc/file"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(put(D + ID + "/file"), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(put(D + ID + "/file"), raw)).andExpect(status().isUnauthorized());
        when(replaceFile.replaceFile(any(), any(), any())).thenThrow(new ConflictException("đã duyệt"));
        mvc.perform(json(put(D + ID + "/file"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void replaceFile_khacLoaiTep_tra400Req003() throws Exception {
        when(replaceFile.replaceFile(any(), any(), any())).thenThrow(new BadRequestException("khác loại tệp"));
        mvc.perform(json(put(D + ID + "/file"), "{\"fileId\":\"" + FILE_ID + "\"}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    // ================= PUT/DELETE /{id}/video-retention-hold =================

    private static String hold(String until, String reason) {
        return "{\"holdUntil\":" + until + ",\"reason\":" + reason + "}";
    }

    private static String future() {
        return "\"" + Instant.now().plus(30, ChronoUnit.DAYS) + "\"";
    }

    @Test
    void hold_hopLe_tra200() throws Exception {
        mvc.perform(json(put(D + ID + "/video-retention-hold"), hold(future(), "\"tranh chấp\"")).with(TestTokens.admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.draftId").value(draft.getId().toString()));
        verify(retention).placeLegalHold(eq(ID), any(), eq("tranh chấp"), eq(TestTokens.USER_ID));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|holdUntil", "{}|reason",
            "{\"reason\":\"r\"}|holdUntil",
            "{\"holdUntil\":null,\"reason\":\"r\"}|holdUntil",
            "{\"holdUntil\":\"2020-01-01T00:00:00Z\",\"reason\":\"r\"}|holdUntil",
            "{\"holdUntil\":\"2999-01-01T00:00:00Z\"}|reason",
            "{\"holdUntil\":\"2999-01-01T00:00:00Z\",\"reason\":\"\"}|reason",
            "{\"holdUntil\":\"2999-01-01T00:00:00Z\",\"reason\":\"   \"}|reason"
    })
    void hold_thieuHoacQuaKhu_tra400(String raw, String field) throws Exception {
        mvc.perform(json(put(D + ID + "/video-retention-hold"), raw).with(TestTokens.admin()))
                .andExpectAll(RequestFixtures.invalidField(field));
        verify(retention, never()).placeLegalHold(any(), any(), any(), any());
    }

    @Test
    void hold_reason1000ok_1001loi() throws Exception {
        mvc.perform(json(put(D + ID + "/video-retention-hold"), hold(future(), "\"" + chars(1000) + "\"")).with(TestTokens.admin()))
                .andExpect(status().isOk());
        mvc.perform(json(put(D + ID + "/video-retention-hold"), hold(future(), "\"" + chars(1001) + "\"")).with(TestTokens.admin()))
                .andExpectAll(RequestFixtures.invalidField("reason"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"2999-13-01T00:00:00Z\"", "\"01/01/2999\"", "\"ngay mai\"", "\"2999-01-01\"", "true", "{}"})
    void hold_ngaySaiDinhDang_tra400Req002(String until) throws Exception {
        mvc.perform(json(put(D + ID + "/video-retention-hold"), hold(until, "\"r\"")).with(TestTokens.admin()))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void hold_quyen_idSai_khongThay() throws Exception {
        String raw = hold(future(), "\"r\"");
        mvc.perform(json(put(D + ID + "/video-retention-hold"), raw).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(put(D + ID + "/video-retention-hold"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(put(D + ID + "/video-retention-hold"), raw)).andExpect(status().isUnauthorized());
        mvc.perform(json(put(D + "abc/video-retention-hold"), raw).with(TestTokens.admin())).andExpectAll(RequestFixtures.malformed());
        when(retention.placeLegalHold(any(), any(), any(), any())).thenThrow(new DraftNotFoundException("x"));
        mvc.perform(json(put(D + ID + "/video-retention-hold"), raw).with(TestTokens.admin())).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void clearHold_hopLe_quyen_idSai() throws Exception {
        mvc.perform(delete(D + ID + "/video-retention-hold").with(TestTokens.admin())).andExpect(status().isOk());
        verify(retention).clearLegalHold(ID, TestTokens.USER_ID);
        mvc.perform(delete(D + ID + "/video-retention-hold").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(delete(D + "x/video-retention-hold").with(TestTokens.admin())).andExpectAll(RequestFixtures.malformed());
    }

    // ================= /{draftId}/tiktok-post =================

    private static String tiktokBody(String extra) {
        return "{\"accountId\":\"" + ACCOUNT + "\",\"settings\":{\"caption\":\"c\",\"privacy\":\"PUBLIC_TO_EVERYONE\","
                + "\"consent\":true,\"commercialDisclosure\":true,\"brandedContent\":true}" + extra + "}";
    }

    @Test
    void tiktokGet_coAttempt200_khongCo204() throws Exception {
        mvc.perform(get(D + ID + "/tiktok-post").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        when(tiktok.findAttempt(any(), any())).thenReturn(Optional.empty());
        mvc.perform(get(D + ID + "/tiktok-post").with(TestTokens.koc())).andExpect(status().isNoContent());
        mvc.perform(get(D + "abc/tiktok-post").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(D + ID + "/tiktok-post").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void tiktokStart_hopLe_tra202() throws Exception {
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody(",\"durationSeconds\":30")).with(TestTokens.koc()))
                .andExpect(status().isAccepted());
        verify(tiktok).start(eq(TestTokens.USER_ID), eq(ID), eq(ACCOUNT), any(TikTokDirectPostPort.Settings.class),
                eq(30), isNull());
    }

    @Test
    void tiktokStart_retryUncertain_truyenXuong() throws Exception {
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody(",\"retryUncertainAttemptId\":\"" + ID + "\""))
                .with(TestTokens.koc())).andExpect(status().isAccepted());
        verify(tiktok).start(eq(TestTokens.USER_ID), eq(ID), eq(ACCOUNT), any(), isNull(), eq(ID));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|accountId", "{}|settings",
            "{\"settings\":{\"consent\":true}}|accountId",
            "{\"accountId\":null,\"settings\":{\"consent\":true}}|accountId",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\"}|settings",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":null}|settings"
    })
    void tiktokStart_thieuTruong_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(D + ID + "/tiktok-post"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.invalidField(field));
        verify(tiktok, never()).start(any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"accountId\":\"abc\",\"settings\":{}}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":\"x\"}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":{\"consent\":\"co\"}}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":{},\"durationSeconds\":\"30s\"}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":{},\"durationSeconds\":99999999999}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":{},\"retryUncertainAttemptId\":\"1\"}",
            "{\"accountId\":", ""})
    void tiktokStart_saiDinhDang_tra400(String raw) throws Exception {
        mvc.perform(json(post(D + ID + "/tiktok-post"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void tiktokStart_chuaDongY_tra400_chuaDuyet409_chuaThamGia403() throws Exception {
        when(tiktok.start(any(), any(), any(), any(), any(), any())).thenThrow(new BadRequestException("Cần đồng ý"));
        mvc.perform(json(post(D + ID + "/tiktok-post"), "{\"accountId\":\"" + ACCOUNT + "\",\"settings\":{\"consent\":false}}")
                .with(TestTokens.koc())).andExpectAll(RequestFixtures.domainBadRequest());
        org.mockito.Mockito.doThrow(new ConflictException("chưa duyệt")).when(tiktok).start(any(), any(), any(), any(), any(), any());
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody("")).with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
        org.mockito.Mockito.doThrow(new OperationNotPermittedException("chưa tham gia"))
                .when(tiktok).start(any(), any(), any(), any(), any(), any());
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody("")).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void tiktokStart_durationKhongDuong_tra400(int duration) throws Exception {
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody(",\"durationSeconds\":" + duration)).with(TestTokens.koc()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tiktokStart_quyen_idSai() throws Exception {
        mvc.perform(json(post(D + "abc/tiktok-post"), tiktokBody("")).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody("")).with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(D + ID + "/tiktok-post"), tiktokBody(""))).andExpect(status().isUnauthorized());
    }

    // ================= /{draftId}/youtube-post =================

    private static String ytBody() {
        return "{\"accountId\":\"" + ACCOUNT + "\",\"settings\":{\"title\":\"t\",\"description\":\"d\",\"privacy\":\"private\","
                + "\"madeForKids\":false,\"paidPromotion\":true,\"consent\":true}}";
    }

    @Test
    void youtubeGet_coJob200_khongLoUploadUrl_khongCo204() throws Exception {
        mvc.perform(get(D + ID + "/youtube-post").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.sessionUrl").doesNotExist());
        when(youtube.find(any(), any())).thenReturn(Optional.empty());
        mvc.perform(get(D + ID + "/youtube-post").with(TestTokens.koc())).andExpect(status().isNoContent());
        mvc.perform(get(D + "abc/youtube-post").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void youtubeStart_hopLe_tra202() throws Exception {
        mvc.perform(json(post(D + ID + "/youtube-post"), ytBody()).with(TestTokens.koc())).andExpect(status().isAccepted());
        verify(youtube).start(eq(TestTokens.USER_ID), eq(ID), eq(ACCOUNT),
                eq(new YouTubeGatewayPort.Settings("t", "d", "private", false, true, true)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|accountId", "{}|settings",
            "{\"settings\":{\"consent\":true}}|accountId",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\"}|settings",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":null}|settings"
    })
    void youtubeStart_thieuTruong_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(D + ID + "/youtube-post"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.invalidField(field));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"accountId\":\"x\",\"settings\":{}}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":{\"madeForKids\":\"khong\"}}",
            "{\"accountId\":\"00000000-0000-0000-0000-0000000000ac\",\"settings\":[]}", "{", ""})
    void youtubeStart_saiDinhDang_tra400(String raw) throws Exception {
        mvc.perform(json(post(D + ID + "/youtube-post"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @CsvSource({"QUOTA_EXCEEDED,429", "PUBLISHING_DISABLED,503", "REAUTH_REQUIRED,422", "KYC_REQUIRED,422", "OTHER,422"})
    void youtubeStart_gatewayFailure_mapStatus(String code, int expected) throws Exception {
        when(youtube.start(any(), any(), any(), any())).thenThrow(new YouTubeGatewayPort.Failure(code, null));
        mvc.perform(json(post(D + ID + "/youtube-post"), ytBody()).with(TestTokens.koc()))
                .andExpect(status().is(expected))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void youtubeStart_domain_quyen() throws Exception {
        mvc.perform(json(post(D + ID + "/youtube-post"), ytBody()).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(D + ID + "/youtube-post"), ytBody())).andExpect(status().isUnauthorized());
        when(youtube.start(any(), any(), any(), any())).thenThrow(new BadRequestException("cần consent"));
        mvc.perform(json(post(D + ID + "/youtube-post"), ytBody()).with(TestTokens.koc())).andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void youtubeRetry_hopLe_idSai_trangThaiSai() throws Exception {
        mvc.perform(post(D + ID + "/youtube-post/retry").with(TestTokens.koc())).andExpect(status().isOk());
        mvc.perform(post(D + "abc/youtube-post/retry").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(youtube.retry(any(), any())).thenThrow(new ConflictException("không retry được"));
        mvc.perform(post(D + ID + "/youtube-post/retry").with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    // ================= /{id}/ai-review (chỉ input) =================

    @Test
    void aiReview_post_get_hopLe() throws Exception {
        mvc.perform(post(D + ID + "/ai-review").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.draftId").value(ID.toString()));
        mvc.perform(get(D + ID + "/ai-review").with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(aiReview).latest(BIZ, TestTokens.USER_ID, false, ID);
    }

    @Test
    void aiReview_idSai_quyen_domain() throws Exception {
        mvc.perform(post(D + "abc/ai-review").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(D + "123/ai-review").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(D + ID + "/ai-review").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(D + ID + "/ai-review").with(TestTokens.moderator())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(D + ID + "/ai-review")).andExpect(status().isUnauthorized());
        when(aiReview.start(any(), anyBoolean(), any())).thenThrow(new ConflictException("hết 3 lượt"));
        mvc.perform(post(D + ID + "/ai-review").with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    // ================= TikTok media ticket =================

    @Test
    void mediaTicket_idSai400_business403_khongToken401() throws Exception {
        mvc.perform(post(D + "abc/tiktok-media-ticket").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(D + ID + "/tiktok-media-ticket").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(D + ID + "/tiktok-media-ticket")).andExpect(status().isUnauthorized());
    }

    @Test
    void mediaTicket_draftKhongTonTai_tra404() throws Exception {
        when(drafts.getById(any(), any(), anyBoolean(), any())).thenThrow(new DraftNotFoundException("x"));
        mvc.perform(post(D + ID + "/tiktok-media-ticket").with(TestTokens.koc())).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void mediaTicket_draftChuaDuyet_tra409() throws Exception {
        ContentDraft notApproved = mock(ContentDraft.class);
        when(notApproved.getStatus()).thenReturn(DraftStatus.SUBMITTED);
        when(drafts.getById(any(), any(), anyBoolean(), any())).thenReturn(notApproved);
        mvc.perform(post(D + ID + "/tiktok-media-ticket").with(TestTokens.koc())).andExpect(status().isConflict());
    }

    @Test
    void mediaTicket_campaignDaDung_tra422Cnt005_campaignServiceLoi_tra503() throws Exception {
        ContentDraft approved = mock(ContentDraft.class);
        when(approved.getStatus()).thenReturn(DraftStatus.APPROVED);
        when(approved.getCampaignId()).thenReturn(CAMPAIGN);
        when(drafts.getById(any(), any(), anyBoolean(), any())).thenReturn(approved);

        org.mockito.Mockito.doThrow(new com.influencer.content.core.domain.exception.CampaignClosedException(
                "Chiến dịch đã dừng/kết thúc")).when(campaignGuard).assertOpen(CAMPAIGN);
        mvc.perform(post(D + ID + "/tiktok-media-ticket").with(TestTokens.koc()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CNT_005"));

        org.mockito.Mockito.doThrow(new com.influencer.content.core.domain.exception
                .VerificationTemporarilyUnavailableException("x", null)).when(campaignGuard).assertOpen(CAMPAIGN);
        mvc.perform(post(D + ID + "/tiktok-media-ticket").with(TestTokens.koc()))
                .andExpect(status().isServiceUnavailable());
        // Chặn trước khi kiểm thoả thuận / cấp vé
        verify(agreements, never()).existsJoined(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "a.b.c.d", "00000000-0000-0000-0000-0000000000e1.x.1.sig"})
    void mediaDownload_ticketSai_tra404(String ticket) throws Exception {
        mvc.perform(get("/api/v1/tiktok-media/" + ticket)).andExpect(status().isNotFound());
        verify(drafts, never()).getById(any(), any(), anyBoolean(), any());
    }

    @Test
    void mediaDownload_ticketSai_khongGoiUseCase() throws Exception {
        mvc.perform(get("/api/v1/tiktok-media/abc").accept(MediaType.ALL));
        verify(drafts, never()).getById(any(), any(), anyBoolean(), any());
    }
}
