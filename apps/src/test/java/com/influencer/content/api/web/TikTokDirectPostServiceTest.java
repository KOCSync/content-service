package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.application.service.TikTokDirectPostService;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TikTokDirectPostServiceTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void releasesOnlyConfirmedUnsentAttempts(boolean rejected) {
        var drafts = mock(ManageDraftUseCase.class);
        var kocs = mock(KocResolvePort.class);
        var agreements = mock(CampaignAgreementPort.class);
        var attempts = mock(TikTokAttemptPort.class);
        var media = mock(TikTokMediaUrlPort.class);
        var provider = mock(TikTokDirectPostPort.class);
        var draft = mock(ContentDraft.class);
        UUID user = UUID.randomUUID(), draftId = UUID.randomUUID(), koc = UUID.randomUUID();
        UUID campaign = UUID.randomUUID(), account = UUID.randomUUID();
        when(drafts.getById(null, user, true, draftId)).thenReturn(draft);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        when(draft.getCampaignId()).thenReturn(campaign);
        when(kocs.resolveKocId(user)).thenReturn(koc);
        when(agreements.existsJoined(campaign, koc)).thenReturn(true);
        when(media.issue(user, draft)).thenReturn(new TikTokMediaUrlPort.Media("https://example.test/video", false));
        when(attempts.reserve(any())).thenReturn(true, false);
        when(attempts.releaseReservation(any())).thenReturn(true);
        when(provider.init(eq(koc), eq(account), any())).thenThrow(rejected
                ? new TikTokDirectPostPort.NotSubmitted("TikTok rejected the media URL")
                : new IllegalStateException("timeout"));
        var service = new TikTokDirectPostService(drafts, kocs, agreements, attempts, media, provider,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), new CampaignOpenGuard(id -> "ACTIVE"));
        var settings = new TikTokDirectPostPort.Settings("", "PUBLIC_TO_EVERYONE", false, false,
                false, false, false, false, true, false);
        if (rejected) {
            assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10))
                    .isInstanceOf(BadRequestException.class).hasMessage("TikTok rejected the media URL");
            verify(attempts).releaseReservation(any());
            verify(attempts, never()).markUncertain(any(), any());
            return;
        }
        assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10))
                .isInstanceOf(IllegalStateException.class);
        verify(attempts).markUncertain(any(), eq(Instant.EPOCH));
        verify(attempts, never()).releaseReservation(any());
        assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10))
                .isInstanceOf(ConflictException.class);
        verify(provider, times(1)).init(eq(koc), eq(account), any());

        UUID previousAttemptId = UUID.randomUUID();
        when(attempts.replaceUncertain(eq(previousAttemptId), any())).thenReturn(true, false);
        assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10, previousAttemptId))
                .isInstanceOf(IllegalStateException.class).hasMessage("timeout");
        assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10, previousAttemptId))
                .isInstanceOf(ConflictException.class);
        verify(provider, times(2)).init(eq(koc), eq(account), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void campaignDaDung_khongDangTikTok(String status) {
        var drafts = mock(ManageDraftUseCase.class);
        var kocs = mock(KocResolvePort.class);
        var agreements = mock(CampaignAgreementPort.class);
        var attempts = mock(TikTokAttemptPort.class);
        var media = mock(TikTokMediaUrlPort.class);
        var provider = mock(TikTokDirectPostPort.class);
        var draft = mock(ContentDraft.class);
        UUID user = UUID.randomUUID(), draftId = UUID.randomUUID(), account = UUID.randomUUID();
        when(drafts.getById(null, user, true, draftId)).thenReturn(draft);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED);
        when(draft.getCampaignId()).thenReturn(UUID.randomUUID());
        var service = new TikTokDirectPostService(drafts, kocs, agreements, attempts, media, provider,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), new CampaignOpenGuard(id -> status));
        var settings = new TikTokDirectPostPort.Settings("", "PUBLIC_TO_EVERYONE", false, false,
                false, false, false, false, true, false);

        assertThatThrownBy(() -> service.start(user, draftId, account, settings, 10))
                .isInstanceOf(CampaignClosedException.class);
        verifyNoInteractions(attempts, media, provider, agreements);
    }
}
