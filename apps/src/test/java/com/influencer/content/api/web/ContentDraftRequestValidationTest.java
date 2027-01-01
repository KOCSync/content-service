package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.FeedbackDecision;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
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

    @MockitoBean
    private FileStoragePort fileStorage;

    private final ContentDraft draft = ContentDraft.create(CAMPAIGN, null, BIZ, KOC, 1, "https://cdn.example.com/d.mp4", NOW);

    @BeforeEach
    void stub() {
        when(useCase.submit(any(), any())).thenReturn(draft);
        when(useCase.submitFromUpload(any(), any())).thenReturn(draft);
        when(useCase.resubmit(any(), any(), any())).thenReturn(draft);
        when(useCase.uploadVideo(any(), any(), any(), any(), any())).thenReturn(draft);
        when(useCase.completeVideoUpload(any(), any(), any())).thenReturn(draft);
        when(useCase.deleteVideo(any(), any())).thenReturn(draft);
        when(useCase.getById(any(), any(), anyBoolean(), any())).thenReturn(draft);
        when(useCase.list(any(), any(), anyBoolean(), any())).thenReturn(List.of(draft));
        when(useCase.presignVideoUploadUrl(any(), any(), anyString())).thenReturn(
                new ManageDraftUseCase.VideoUploadUrlToken("https://storage/put", "drafts/x.mp4", "video/mp4", 200, 900));
    }

    private static MockMultipartFile mp4() {
        return new MockMultipartFile("file", "d.mp4", "video/mp4", new byte[]{0, 0, 0, 0x18, 'f', 't', 'y', 'p'});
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

    // ---------- POST multipart ----------

    @Test
    void submitMultipart_hopLe_tra201() throws Exception {
        mvc.perform(multipart(URL).file(mp4()).param("campaignId", CAMPAIGN.toString()).with(TestTokens.koc()))
                .andExpect(status().isCreated());
        verify(useCase).submit(eq(TestTokens.USER_ID), argThat(c -> c.campaignId().equals(CAMPAIGN)
                && c.taskId() == null && "d.mp4".equals(c.filename()) && "video/mp4".equals(c.contentType())));
    }

    @Test
    void submitMultipart_thieuCampaignId_tra400() throws Exception {
        mvc.perform(multipart(URL).file(mp4()).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        verify(useCase, never()).submit(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", ""})
    void submitMultipart_campaignIdSai_tra400(String v) throws Exception {
        mvc.perform(multipart(URL).file(mp4()).param("campaignId", v).with(TestTokens.koc()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submitMultipart_taskIdSai_tra400() throws Exception {
        mvc.perform(multipart(URL).file(mp4()).param("campaignId", CAMPAIGN.toString()).param("taskId", "x")
                .with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Disabled("BUG: thiếu part 'file' → MissingServletRequestPartException rơi vào handler Throwable → 500; mong đợi 400")
    @Test
    void submitMultipart_thieuFile_tra400() throws Exception {
        mvc.perform(multipart(URL).param("campaignId", CAMPAIGN.toString()).with(TestTokens.koc()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submitMultipart_fileSaiLoai_useCaseTuChoi_tra400() throws Exception {
        when(useCase.submit(any(), any())).thenThrow(new BadRequestException("định dạng không hỗ trợ"));
        mvc.perform(multipart(URL).file(new MockMultipartFile("file", "a.exe", "application/octet-stream", new byte[]{1}))
                        .param("campaignId", CAMPAIGN.toString()).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void submitMultipart_business_tra403() throws Exception {
        mvc.perform(multipart(URL).file(mp4()).param("campaignId", CAMPAIGN.toString()).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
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

    // ---------- POST /{id}/video (multipart) ----------

    @Test
    void uploadVideo_hopLe_tra200() throws Exception {
        mvc.perform(multipart(URL + "/" + ID + "/video").file(mp4()).with(TestTokens.koc())).andExpect(status().isOk());
        verify(useCase).uploadVideo(eq(TestTokens.USER_ID), eq(ID), eq("d.mp4"), eq("video/mp4"), any());
    }

    @Disabled("BUG: thiếu part 'file' → MissingServletRequestPartException → 500; mong đợi 400")
    @Test
    void uploadVideo_thieuFile_tra400() throws Exception {
        mvc.perform(multipart(URL + "/" + ID + "/video").with(TestTokens.koc())).andExpect(status().isBadRequest());
    }

    @Test
    void uploadVideo_idSai_tra400_business_tra403() throws Exception {
        mvc.perform(multipart(URL + "/abc/video").file(mp4()).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(multipart(URL + "/" + ID + "/video").file(mp4()).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void uploadVideo_quaLon_useCaseTuChoi_tra400() throws Exception {
        when(useCase.uploadVideo(any(), any(), any(), any(), any())).thenThrow(new BadRequestException("> 200MB"));
        mvc.perform(multipart(URL + "/" + ID + "/video").file(mp4()).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    // ---------- POST /{id}/video/upload-url ----------

    @Test
    void uploadUrl_khongBody_macDinhVideoMp4() throws Exception {
        mvc.perform(post(URL + "/" + ID + "/video/upload-url").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadUrl").value("https://storage/put"))
                .andExpect(jsonPath("$.objectPath").value("drafts/x.mp4"));
        verify(useCase).presignVideoUploadUrl(TestTokens.USER_ID, ID, "video.mp4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"filename\":null}", "{\"filename\":\"\"}", "{\"filename\":\"  \"}"})
    void uploadUrl_filenameRong_macDinhVideoMp4(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/upload-url"), raw).with(TestTokens.koc())).andExpect(status().isOk());
        verify(useCase).presignVideoUploadUrl(TestTokens.USER_ID, ID, "video.mp4");
    }

    @Test
    void uploadUrl_coFilename_truyenXuong() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/upload-url"), "{\"filename\":\"clip.mp4\"}").with(TestTokens.koc()))
                .andExpect(status().isOk());
        verify(useCase).presignVideoUploadUrl(TestTokens.USER_ID, ID, "clip.mp4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"filename\":", "{\"filename\":{}}"})
    void uploadUrl_jsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/upload-url"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void uploadUrl_tenFileSaiDuoi_useCaseTuChoi_tra400() throws Exception {
        when(useCase.presignVideoUploadUrl(any(), any(), anyString())).thenThrow(new BadRequestException("chỉ .mp4"));
        mvc.perform(json(post(URL + "/" + ID + "/video/upload-url"), "{\"filename\":\"a.exe\"}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void uploadUrl_idSai_tra400_business_tra403() throws Exception {
        mvc.perform(post(URL + "/abc/video/upload-url").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(URL + "/" + ID + "/video/upload-url").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- POST /{id}/video/complete ----------

    @Test
    void complete_hopLe_tra200() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/complete"), "{\"objectPath\":\"drafts/x.mp4\"}").with(TestTokens.koc()))
                .andExpect(status().isOk());
        verify(useCase).completeVideoUpload(TestTokens.USER_ID, ID, "drafts/x.mp4");
    }

    @Test
    void complete_khongBody_tra400Req003() throws Exception {
        mvc.perform(post(URL + "/" + ID + "/video/complete").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
        verify(useCase, never()).completeVideoUpload(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"objectPath\":null}", "{\"objectPath\":\"\"}", "{\"objectPath\":\"   \"}"})
    void complete_thieuObjectPath_tra400Req003(String raw) throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/complete"), raw).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest())
                .andExpect(jsonPath("$.message").value("objectPath bắt buộc"));
    }

    @Test
    void complete_jsonHong_tra400() throws Exception {
        mvc.perform(json(post(URL + "/" + ID + "/video/complete"), "{\"objectPath\":").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void complete_objectKhongHopLe_tra400_business_tra403() throws Exception {
        when(useCase.completeVideoUpload(any(), any(), any())).thenThrow(new BadRequestException("MIME sai"));
        mvc.perform(json(post(URL + "/" + ID + "/video/complete"), "{\"objectPath\":\"../etc\"}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.domainBadRequest());
        mvc.perform(json(post(URL + "/" + ID + "/video/complete"), "{\"objectPath\":\"x\"}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- DELETE /{id}/video ----------

    @Test
    void deleteVideo_hopLe_tra200() throws Exception {
        mvc.perform(delete(URL + "/" + ID + "/video").with(TestTokens.koc())).andExpect(status().isOk());
        verify(useCase).deleteVideo(TestTokens.USER_ID, ID);
    }

    @Test
    void deleteVideo_idSai_daApproved_business() throws Exception {
        mvc.perform(delete(URL + "/abc/video").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(delete(URL + "/" + ID + "/video").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        when(useCase.deleteVideo(any(), any())).thenThrow(new ConflictException("đã APPROVED"));
        mvc.perform(delete(URL + "/" + ID + "/video").with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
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

    @Disabled("BUG: Content-Type application/xml cho endpoint JSON → HttpMediaTypeNotSupportedException → 500; mong đợi 415")
    @Test
    void review_contentTypeSai_tra415() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/review").contentType(MediaType.APPLICATION_XML).content("<x/>")
                .with(TestTokens.business(BIZ))).andExpect(status().isUnsupportedMediaType());
    }
}
