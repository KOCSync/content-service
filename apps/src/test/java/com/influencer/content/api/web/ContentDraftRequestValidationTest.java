package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.FeedbackDecision;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu request đầu vào — /api/v1/content-drafts (ContentDraftController). */
@WebMvcTest(controllers = ContentDraftController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ContentDraftRequestValidationTest {

    private static final String URL = "/api/v1/content-drafts";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final java.util.UUID FILE_ID = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000f9");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ManageDraftUseCase useCase;

    private final ContentDraft draft = ContentDraft.create(CAMPAIGN, null, BIZ, KOC, 1, "https://cdn.example.com/d.mp4", NOW);

    @BeforeEach
    void stub() {
        when(useCase.submitFromUpload(any(), any())).thenReturn(draft);
        when(useCase.resubmit(any(), any(), any())).thenReturn(draft);
        when(useCase.getById(any(), any(), anyBoolean(), any())).thenReturn(draft);
        when(useCase.list(any(), any(), anyBoolean(), any())).thenReturn(List.of(draft));
    }

    // ---------- POST /from-upload ----------

    @Test
    void fromUpload_hopLe_tra201() throws Exception {
        mvc.perform(json(post(URL + "/from-upload"), "{\"campaignId\":\"" + CAMPAIGN + "\",\"fileId\":\"" + FILE_ID + "\"}")
                        .with(TestTokens.koc()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(draft.getId().toString()));
        verify(useCase).submitFromUpload(TestTokens.USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN, null, FILE_ID));
    }

    @Test
    void fromUpload_coTaskId_tra201() throws Exception {
        mvc.perform(json(post(URL + "/from-upload"), "{\"campaignId\":\"" + CAMPAIGN + "\",\"taskId\":\"" + ID
                        + "\",\"fileId\":\"" + FILE_ID + "\"}").with(TestTokens.koc()))
                .andExpect(status().isCreated());
        verify(useCase).submitFromUpload(TestTokens.USER_ID,
                new ManageDraftUseCase.SubmitFromUploadCommand(CAMPAIGN, ID, FILE_ID));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|campaignId",
            "{}|fileId",
            "{\"fileId\":\"00000000-0000-0000-0000-0000000000f9\"}|campaignId",
            "{\"campaignId\":null,\"fileId\":\"00000000-0000-0000-0000-0000000000f9\"}|campaignId",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\"}|fileId",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"fileId\":null}|fileId"
    })
    void fromUpload_thieuTruong_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(URL + "/from-upload"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.invalidField(field));
        verify(useCase, never()).submitFromUpload(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"campaignId\":\"abc\",\"fileId\":\"00000000-0000-0000-0000-0000000000f9\"}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"fileId\":\"x\"}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"taskId\":\"1\",\"fileId\":\"00000000-0000-0000-0000-0000000000f9\"}",
            "{\"campaignId\":123,\"fileId\":\"00000000-0000-0000-0000-0000000000f9\"}",
            "{\"campaignId\":",
            ""
    })
    void fromUpload_saiDinhDang_tra400Req002(String raw) throws Exception {
        mvc.perform(json(post(URL + "/from-upload"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void fromUpload_business_tra403_khongToken_tra401() throws Exception {
        String raw = "{\"campaignId\":\"" + CAMPAIGN + "\",\"fileId\":\"" + FILE_ID + "\"}";
        mvc.perform(json(post(URL + "/from-upload"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(URL + "/from-upload"), raw)).andExpect(status().isUnauthorized());
    }

    @Test
    void fromUpload_chuaNhanHang_tra403_fileKhongHopLe_tra400() throws Exception {
        String raw = "{\"campaignId\":\"" + CAMPAIGN + "\",\"fileId\":\"" + FILE_ID + "\"}";
        when(useCase.submitFromUpload(any(), any())).thenThrow(new OperationNotPermittedException("chưa nhận hàng"));
        mvc.perform(json(post(URL + "/from-upload"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        doThrow(new BadRequestException("file không hợp lệ")).when(useCase).submitFromUpload(any(), any());
        mvc.perform(json(post(URL + "/from-upload"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    // ---------- POST /{id}/resubmit ----------

    @Test
    void resubmit_hopLe_tra201() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), "{\"mediaUrl\":\"https://cdn/x.mp4\"}").with(TestTokens.koc()))
                .andExpect(status().isCreated());
        verify(useCase).resubmit(TestTokens.USER_ID, ID, new ManageDraftUseCase.ResubmitCommand("https://cdn/x.mp4"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"mediaUrl\":null}", "{\"mediaUrl\":\"\"}", "{\"mediaUrl\":\"   \"}"})
    void resubmit_thieuMediaUrl_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.invalidField("mediaUrl"));
    }

    @Test
    void resubmit_mediaUrlBien_500ok_501loi() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), "{\"mediaUrl\":\"" + chars(500) + "\"}").with(TestTokens.koc()))
                .andExpect(status().isCreated());
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), "{\"mediaUrl\":\"" + chars(501) + "\"}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.invalidField("mediaUrl"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"mediaUrl\":", "{\"mediaUrl\":[]}", ""})
    void resubmit_jsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void resubmit_idSai_khongThay_saiTrangThai() throws Exception {
        String raw = "{\"mediaUrl\":\"https://cdn/x.mp4\"}";
        mvc.perform(json(post(URL + "/abc/resubmit"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(useCase.resubmit(any(), any(), any())).thenThrow(new DraftNotFoundException("x"));
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.notFound());
        doThrow(new ConflictException("không ở REVISION_REQUESTED")).when(useCase).resubmit(any(), any(), any());
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void resubmit_business_tra403() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/resubmit"), "{\"mediaUrl\":\"x\"}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- GET list / mine / {id} ----------

    @Test
    void list_hopLe_locStatus() throws Exception {
        mvc.perform(get(URL).param("campaignId", CAMPAIGN.toString()).param("status", "SUBMITTED").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(URL).param("status", "APPROVED").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @CsvSource({"status,KHONG_CO", "status,submitted_x", "status,1", "campaignId,abc"})
    void list_queryParamSai_tra400(String name, String value) throws Exception {
        mvc.perform(get(URL).param(name, value).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void list_moderator_tra403_khongToken_tra401() throws Exception {
        mvc.perform(get(URL).with(TestTokens.moderator())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void mine_hopLe_vaStatusSai() throws Exception {
        mvc.perform(get(URL + "/mine").param("status", "SUBMITTED").with(TestTokens.koc())).andExpect(status().isOk());
        mvc.perform(get(URL + "/mine").param("status", "XYZ").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(URL + "/mine").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void getById_hopLe_noStore() throws Exception {
        mvc.perform(get(URL + "/" + ID).with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(draft.getId().toString()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void getById_idSai_khongThay() throws Exception {
        mvc.perform(get(URL + "/abc").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(useCase.getById(any(), any(), anyBoolean(), any())).thenThrow(new DraftNotFoundException("x"));
        mvc.perform(get(URL + "/" + ID).with(TestTokens.koc())).andExpectAll(RequestFixtures.notFound());
    }

    // ---------- PUT /{id}/review ----------

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"decision\":\"APPROVED\"}|APPROVED",
            "{\"decision\":\"REVISION_REQUESTED\",\"comment\":\"sửa lại\"}|REVISION_REQUESTED"
    })
    void review_hopLe_tra200(String raw, String decision) throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(useCase).review(eq(BIZ), eq(TestTokens.USER_ID), eq(ID),
                argThat(c -> c.decision() == FeedbackDecision.valueOf(decision)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"decision\":null}", "{\"decision\":\"\"}", "{\"decision\":\"  \"}",
            "{\"decision\":\"approved\"}", "{\"decision\":\"REJECTED\"}", "{\"decision\":\"APPROVED \"}"})
    void review_decisionThieuHoacSai_tra400(String raw) throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("decision"));
        verify(useCase, never()).review(any(), any(), any(), any());
    }

    @Test
    void review_comment2000ok_2001loi() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/review"), "{\"decision\":\"APPROVED\",\"comment\":\"" + chars(2000) + "\"}")
                .with(TestTokens.business(BIZ))).andExpect(status().isOk());
        mvc.perform(json(put(URL + "/" + ID + "/review"), "{\"decision\":\"APPROVED\",\"comment\":\"" + chars(2001) + "\"}")
                .with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.invalidField("comment"));
    }

    @Test
    void review_yeuCauSuaThieuComment_domainTuChoi_tra400() throws Exception {
        when(useCase.review(any(), any(), any(), any())).thenThrow(new BadRequestException("comment bắt buộc"));
        mvc.perform(json(put(URL + "/" + ID + "/review"), "{\"decision\":\"REVISION_REQUESTED\"}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"decision\":", "{\"decision\":1}", "{\"decision\":[\"APPROVED\"]}", ""})
    void review_jsonHongSaiKieu_tra400(String raw) throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void review_idSai_daDuyet_koc_thieuClaim() throws Exception {
        String raw = "{\"decision\":\"APPROVED\"}";
        mvc.perform(json(put(URL + "/abc/review"), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        when(useCase.review(any(), any(), any(), any())).thenThrow(new ConflictException("đã duyệt"));
        mvc.perform(json(put(URL + "/" + ID + "/review"), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void review_khongToken_tra401() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/review"), "{\"decision\":\"APPROVED\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void review_contentTypeSai_tra415() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/review").contentType(MediaType.APPLICATION_XML).content("<x/>")
                .with(TestTokens.business(BIZ))).andExpect(status().isUnsupportedMediaType());
    }
}
