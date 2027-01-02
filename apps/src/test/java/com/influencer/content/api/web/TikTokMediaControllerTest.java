package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TikTokMediaControllerTest {
    private final ManageDraftUseCase drafts = mock(ManageDraftUseCase.class);
    private final CampaignAgreementPort agreements = mock(CampaignAgreementPort.class);
    private final KocResolvePort kocs = mock(KocResolvePort.class);
    private final String[] campaignStatus = {"ACTIVE"};
    private final TikTokMediaController controller = new TikTokMediaController(drafts, agreements, kocs,
            "test-key-with-at-least-32-characters", "https://ko-sync.io.vn/content/api/v1/tiktok-media/",
            new com.influencer.content.core.application.service.CampaignOpenGuard(c -> campaignStatus[0]));
    private final UUID user = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(user.toString())
            .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();

    @Test
    void legacyPodPathIsIgnored_onlyUploadServiceSourceIsServed_andRechecksOwner() throws Exception {
        ContentDraft draft = mock(ContentDraft.class);
        when(drafts.getById(null, user, true, id)).thenReturn(draft);
        when(draft.getId()).thenReturn(id);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        UUID campaign = UUID.randomUUID();
        UUID koc = UUID.randomUUID();
        when(draft.getCampaignId()).thenReturn(campaign);
        when(kocs.resolveKocId(user)).thenReturn(koc);
        when(agreements.existsJoined(campaign, koc)).thenReturn(true);
        // Bản ghi cũ còn trỏ file trên pod: không đọc pod nữa, chỉ nhận nguồn Cloudinary từ preview
        when(draft.getVideoFilePath()).thenReturn("draft.mp4");
        when(drafts.preview(draft)).thenReturn(new ManageDraftUseCase.DraftPreview(
                "https://evil.example/x.mp4", "video/mp4", "x.mp4", 3));
        String url = controller.create(id, jwt).getBody().get("url");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThatThrownBy(() -> controller.download(url.substring(url.lastIndexOf('/') + 1), response))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        verify(drafts, times(3)).getById(null, user, true, id);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CANCELLED", "COMPLETED", "cancelled"})
    void campaignDaDungHoacKetThuc_khongCapVe(String status) {
        ContentDraft draft = mock(ContentDraft.class);
        when(drafts.getById(null, user, true, id)).thenReturn(draft);
        when(draft.getId()).thenReturn(id);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        when(draft.getCampaignId()).thenReturn(UUID.randomUUID());
        campaignStatus[0] = status;
        assertThatThrownBy(() -> controller.create(id, jwt))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        verifyNoInteractions(agreements, kocs);
        verify(drafts, never()).preview(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"ACTIVE", "READY_TO_RECRUIT"})
    void campaignConMo_vanCapVe(String status) {
        ContentDraft draft = mock(ContentDraft.class);
        when(drafts.getById(null, user, true, id)).thenReturn(draft);
        when(draft.getId()).thenReturn(id);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        UUID campaign = UUID.randomUUID();
        UUID koc = UUID.randomUUID();
        when(draft.getCampaignId()).thenReturn(campaign);
        when(kocs.resolveKocId(user)).thenReturn(koc);
        when(agreements.existsJoined(campaign, koc)).thenReturn(true);
        when(drafts.preview(draft)).thenReturn(new ManageDraftUseCase.DraftPreview(
                "https://res.cloudinary.com/x.mp4", "video/mp4", "x.mp4", 3));
        campaignStatus[0] = status;
        assertThat(controller.create(id, jwt).getBody().get("url"))
                .startsWith("https://ko-sync.io.vn/content/api/v1/tiktok-media/");
    }

    @Test
    void requiresCampaignAgreementBeforeIssuingTicket() {
        ContentDraft draft = mock(ContentDraft.class);
        when(drafts.getById(null, user, true, id)).thenReturn(draft);
        when(draft.getId()).thenReturn(id);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        assertThatThrownBy(() -> controller.create(id, jwt)).isInstanceOf(ResponseStatusException.class);
        verify(drafts, never()).preview(any());
    }

    @Test
    void refusesUnapprovedDraftAndTamperedTicket() {
        ContentDraft draft = mock(ContentDraft.class);
        when(drafts.getById(null, user, true, id)).thenReturn(draft);
        when(draft.getStatus()).thenReturn(DraftStatus.SUBMITTED);
        assertThatThrownBy(() -> controller.create(id, jwt)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.download("bad.ticket", new MockHttpServletResponse()))
                .isInstanceOf(ResponseStatusException.class);
        verify(drafts, never()).preview(any());
    }
}
