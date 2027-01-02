package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.core.domain.model.FeedbackDecision;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.Instant;
import java.util.ArrayList;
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
 * SEC-1 — ngan truy cap cheo doanh nghiep cho content-drafts:
 * - Quyen: KOC submit duoc, BUSINESS khong (403); review nguoc lai.
 * - Tenant: BUSINESS thieu claim -> 403 CNT_002; ADMIN/KOC -> businessId null.
 * - Claim truyen xuong use case: businessId + isKoc + userId.
 */
@WebMvcTest(controllers = ContentDraftController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ContentDraftControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BIZ_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID DRAFT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeDraftUseCase useCase;

    @TestConfiguration
    static class FakeDraftUseCaseConfig {
        @Bean
        FakeDraftUseCase fakeDraftUseCase() {
            return new FakeDraftUseCase();
        }
    }

    @Test
    void submitFromUpload_koc_tra201VaTruyenUserIdVaFileId() throws Exception {
        UUID fileId = UUID.randomUUID();
        mockMvc.perform(post("/api/v1/content-drafts/from-upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignId\":\"" + CAMPAIGN_ID + "\",\"fileId\":\"" + fileId + "\"}")
                        .with(TestTokens.koc()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(useCase.draft.getId().toString()))
                .andExpect(jsonPath("$.videoFileUrl").doesNotExist());

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedFromUpload.campaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(useCase.capturedFromUpload.fileId()).isEqualTo(fileId);
    }

    @Test
    void submitFromUpload_business_biChan403() throws Exception {
        mockMvc.perform(post("/api/v1/content-drafts/from-upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campaignId\":\"" + CAMPAIGN_ID + "\",\"fileId\":\"" + UUID.randomUUID() + "\"}")
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void resubmit_koc_tra201VaBatBuocMediaMoi() throws Exception {
        mockMvc.perform(post("/api/v1/content-drafts/{id}/resubmit", DRAFT_ID)
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mediaUrl\":\"https://cdn.example.com/new.mp4\"}"))
                .andExpect(status().isCreated());

        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedDraftId).isEqualTo(DRAFT_ID);

        mockMvc.perform(post("/api/v1/content-drafts/{id}/resubmit", DRAFT_ID)
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mediaUrl\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_koc_truyenIsKocTrueVaBusinessIdNull() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(useCase.capturedIsKoc).isTrue();
        assertThat(useCase.capturedBusinessId).isNull();
        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
    }

    @Test
    void list_business_truyenClaimVaIsKocFalse() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts").with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedIsKoc).isFalse();
    }

    @Test
    void list_thieuClaim_tra403() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts")
                        .with(TestTokens.businessWithoutTenantClaim()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"))
                .andExpect(jsonPath("$.message", containsString("business_profile_id")));
    }

    @Test
    void list_admin_khongLocTenant() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts").with(TestTokens.admin()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedBusinessId).isNull();
        assertThat(useCase.capturedIsKoc).isFalse();
    }

    @Test
    void getById_business_truyenClaim() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts/" + DRAFT_ID)
                        .with(TestTokens.business(BIZ_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.draft.getId().toString()));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedDraftId).isEqualTo(DRAFT_ID);
    }

    @Test
    void review_business_truyenClaimVaDecision() throws Exception {
        mockMvc.perform(put("/api/v1/content-drafts/" + DRAFT_ID + "/review")
                        .with(TestTokens.business(BIZ_A))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVED\",\"comment\":\"dep\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(useCase.draft.getId().toString()));

        assertThat(useCase.capturedBusinessId).isEqualTo(BIZ_A);
        assertThat(useCase.capturedReview.decision()).isEqualTo(FeedbackDecision.APPROVED);
    }

    @Test
    void review_koc_biChan403() throws Exception {
        mockMvc.perform(put("/api/v1/content-drafts/" + DRAFT_ID + "/review")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CNT_002"));
    }

    @Test
    void getById_koc_truyenIsKocVaUserId() throws Exception {
        mockMvc.perform(get("/api/v1/content-drafts/" + DRAFT_ID).with(TestTokens.koc()))
                .andExpect(status().isOk());

        assertThat(useCase.capturedIsKoc).isTrue();
        assertThat(useCase.capturedUserId).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedBusinessId).isNull();
    }

    /** Fake ghi nhan tham so controller truyen xuong de assert claim/tenant. */
    @Test
    void resubmit_campaignDaDung_tra422Cnt005_campaignServiceLoi_tra503() throws Exception {
        try {
            useCase.failure = new com.influencer.content.core.domain.exception.CampaignClosedException(
                    "Chiến dịch đã dừng/kết thúc");
            mockMvc.perform(post("/api/v1/content-drafts/{id}/resubmit", DRAFT_ID)
                            .with(TestTokens.koc())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mediaUrl\":\"https://cdn.example.com/new.mp4\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("CNT_005"))
                    .andExpect(jsonPath("$.message").value("Chiến dịch đã dừng/kết thúc"));

            useCase.failure = new com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException(
                    "Chưa kiểm tra được trạng thái chiến dịch, vui lòng thử lại sau", null);
            mockMvc.perform(post("/api/v1/content-drafts/{id}/resubmit", DRAFT_ID)
                            .with(TestTokens.koc())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mediaUrl\":\"https://cdn.example.com/new.mp4\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("SYS_002"));
        } finally {
            useCase.failure = null;
        }
    }

    static class FakeDraftUseCase implements ManageDraftUseCase {
        @Override
        public DraftPreview preview(ContentDraft draft) {
            return null;
        }
        UUID capturedBusinessId;
        UUID capturedUserId;
        UUID capturedDraftId;
        boolean capturedIsKoc;
        SubmitFromUploadCommand capturedFromUpload;
        ReviewCommand capturedReview;
        RuntimeException failure;

        final ContentDraft draft;
        final List<ContentDraft> listResult = new ArrayList<>();
        final List<DraftFeedback> feedbacksResult = new ArrayList<>();

        FakeDraftUseCase() {
            draft = ContentDraft.create(CAMPAIGN_ID, null, BIZ_A, KOC_ID, 1,
                    "https://cdn.example.com/d.mp4", NOW);
            listResult.add(draft);
        }

        @Override
        public ContentDraft resubmit(UUID callerUserId, UUID previousDraftId, ResubmitCommand command) {
            if (failure != null) {
                throw failure;
            }
            capturedUserId = callerUserId;
            capturedDraftId = previousDraftId;
            return draft;
        }

        @Override
        public DraftFeedback review(UUID businessId, UUID reviewerUserId, UUID draftId,
                                    ReviewCommand command) {
            capturedBusinessId = businessId;
            capturedUserId = reviewerUserId;
            capturedDraftId = draftId;
            capturedReview = command;
            return DraftFeedback.create(draftId, reviewerUserId, command.decision(),
                    command.comment(), NOW);
        }

        @Override
        public List<ContentDraft> list(UUID businessId, UUID callerUserId, boolean isKoc,
                                       UUID campaignId) {
            capturedBusinessId = businessId;
            capturedUserId = callerUserId;
            capturedIsKoc = isKoc;
            capturedDraftId = campaignId;
            return listResult;
        }

        @Override
        public ContentDraft getById(UUID businessId, UUID callerUserId, boolean isKoc,
                                    UUID draftId) {
            capturedBusinessId = businessId;
            capturedUserId = callerUserId;
            capturedIsKoc = isKoc;
            capturedDraftId = draftId;
            return draft;
        }

        @Override
        public List<DraftFeedback> feedbacksOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                               UUID draftId) {
            // khong ghi nhan — controller truyen draft.getId() (khac id request) sau getById
            return feedbacksResult;
        }

        @Override
        public ContentDraft submitFromUpload(UUID callerUserId, SubmitFromUploadCommand command) {
            capturedUserId = callerUserId;
            capturedFromUpload = command;
            return draft;
        }
    }

    // ===== đã bỏ lưu file trên pod: multipart / presign / complete / xoá video =====

    @Test
    void multipartSubmit_daBo_405() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "draft.mp4", "video/mp4", new byte[]{'f', 't', 'y', 'p'});
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/content-drafts")
                        .file(file)
                        .param("campaignId", CAMPAIGN_ID.toString())
                        .with(TestTokens.koc()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void multipartVideoUpload_daBo_404() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "draft.mp4", "video/mp4", new byte[]{'f', 't', 'y', 'p'});
        mockMvc.perform(MockMvcRequestBuilders.multipart("/api/v1/content-drafts/" + DRAFT_ID + "/video")
                        .file(file)
                        .with(TestTokens.koc()))
                .andExpect(status().isNotFound());
    }

    @Test
    void presignVaComplete_daBo_404() throws Exception {
        mockMvc.perform(post("/api/v1/content-drafts/" + DRAFT_ID + "/video/upload-url")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"filename\":\"review.mp4\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/content-drafts/" + DRAFT_ID + "/video/complete")
                        .with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"objectPath\":\"" + DRAFT_ID + "/a.mp4\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteVideo_daBo_404() throws Exception {
        mockMvc.perform(delete("/api/v1/content-drafts/" + DRAFT_ID + "/video")
                        .with(TestTokens.koc()))
                .andExpect(status().isNotFound());
    }
}
