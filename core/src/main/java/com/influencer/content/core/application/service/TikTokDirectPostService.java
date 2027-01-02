package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.TikTokAttemptPort;
import com.influencer.content.core.application.port.out.TikTokDirectPostPort;
import com.influencer.content.core.application.port.out.TikTokMediaUrlPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.DraftStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Reserves before an external call; an ambiguous failure must never trigger an automatic retry. */
public final class TikTokDirectPostService {
    private final ManageDraftUseCase drafts;
    private final KocResolvePort kocs;
    private final CampaignAgreementPort agreements;
    private final TikTokAttemptPort attempts;
    private final TikTokMediaUrlPort media;
    private final TikTokDirectPostPort provider;
    private final Clock clock;
    private final CampaignOpenGuard campaignGuard;

    public TikTokDirectPostService(ManageDraftUseCase drafts, KocResolvePort kocs,
            CampaignAgreementPort agreements, TikTokAttemptPort attempts, TikTokMediaUrlPort media,
            TikTokDirectPostPort provider, Clock clock, CampaignOpenGuard campaignGuard) {
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.drafts = drafts;
        this.kocs = kocs;
        this.agreements = agreements;
        this.attempts = attempts;
        this.media = media;
        this.provider = provider;
        this.clock = clock;
    }

    public Optional<TikTokAttemptPort.Attempt> findAttempt(UUID userId, UUID draftId) {
        var draft = drafts.getById(null, userId, true, draftId);
        return attempts.findByDraftId(draftId).filter(attempt -> draft.getKocId().equals(attempt.kocId()));
    }

    public TikTokAttemptPort.Attempt start(UUID userId, UUID draftId, UUID accountId,
            TikTokDirectPostPort.Settings settings, Integer durationSeconds) {
        return start(userId, draftId, accountId, settings, durationSeconds, null);
    }

    public TikTokAttemptPort.Attempt start(UUID userId, UUID draftId, UUID accountId,
            TikTokDirectPostPort.Settings settings, Integer durationSeconds, UUID retryUncertainAttemptId) {
        if (userId == null || draftId == null || accountId == null || settings == null || !settings.consent()) {
            throw new BadRequestException("Cần chọn tài khoản và đồng ý đăng bài");
        }
        var draft = drafts.getById(null, userId, true, draftId);
        campaignGuard.assertOpen(draft.getCampaignId());
        if (draft.getStatus() != DraftStatus.APPROVED) throw new ConflictException("Bản nháp chưa được duyệt");
        UUID kocId = kocs.resolveKocId(userId);
        if (!agreements.existsJoined(draft.getCampaignId(), kocId)) {
            throw new OperationNotPermittedException("KOC chưa tham gia chiến dịch");
        }
        var file = media.issue(userId, draft);
        Instant now = clock.instant();
        var attempt = new TikTokAttemptPort.Attempt(UUID.randomUUID(), draftId, draft.getCampaignId(),
                kocId, accountId, "RESERVED", null, now, now);
        boolean reserved = retryUncertainAttemptId == null
                ? attempts.reserve(attempt)
                : attempts.replaceUncertain(retryUncertainAttemptId, attempt);
        if (!reserved) throw new ConflictException("Yêu cầu đăng TikTok đã thay đổi. Hãy kiểm tra lại trạng thái.");
        try {
            String publishId = provider.init(kocId, accountId,
                    new TikTokDirectPostPort.Request(settings, file.url(), file.photo(), durationSeconds));
            if (!attempts.setSubmitted(attempt.id(), publishId, clock.instant())) {
                throw new IllegalStateException("Không lưu được trạng thái yêu cầu đăng");
            }
            return attempts.findByDraftId(draftId).orElseThrow();
        } catch (TikTokDirectPostPort.NotSubmitted e) {
            if (!attempts.releaseReservation(attempt.id())) {
                throw new IllegalStateException("Không thể mở lại yêu cầu đăng TikTok", e);
            }
            throw new BadRequestException(e.getMessage());
        } catch (RuntimeException e) {
            attempts.markUncertain(attempt.id(), clock.instant());
            throw e;
        }
    }
}
