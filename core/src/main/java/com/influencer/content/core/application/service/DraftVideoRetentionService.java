package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.VideoRetentionReason;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public class DraftVideoRetentionService implements ManageDraftVideoRetentionUseCase {
    private final DraftRepositoryPort drafts;
    private final ContentAuditLogPort audit;
    private final Clock clock;
    private final Duration terminalRetention;
    private final Duration deletedKocRetention;

    public DraftVideoRetentionService(DraftRepositoryPort drafts, ContentAuditLogPort audit,
                                      Clock clock, Duration terminalRetention,
                                      Duration deletedKocRetention) {
        this.drafts = drafts;
        this.audit = audit;
        this.clock = clock;
        this.terminalRetention = terminalRetention;
        this.deletedKocRetention = deletedKocRetention;
    }

    @Override
    public void markCampaignTerminal(UUID campaignId, Instant occurredAt) {
        Instant deadline = occurredAt.plus(terminalRetention);
        drafts.findVideosByCampaignId(campaignId).forEach(draft -> {
            draft.scheduleVideoDeletion(deadline, VideoRetentionReason.CAMPAIGN_TERMINAL);
            drafts.save(draft);
            appendUpdate(draft, "CAMPAIGN_TERMINAL", null);
        });
    }

    @Override
    public void markKocDeleted(UUID kocId, Instant occurredAt) {
        Instant deadline = occurredAt.plus(deletedKocRetention);
        drafts.findVideosByKocId(kocId).forEach(draft -> {
            draft.scheduleVideoDeletion(deadline, VideoRetentionReason.KOC_PROFILE_DELETED);
            drafts.save(draft);
            appendUpdate(draft, "KOC_PROFILE_DELETED", null);
        });
    }

    @Override
    public ContentDraft placeLegalHold(UUID draftId, Instant holdUntil, String reason, UUID actorId) {
        ContentDraft draft = requireDraft(draftId);
        draft.placeVideoLegalHold(holdUntil, reason, clock.instant());
        ContentDraft saved = drafts.save(draft);
        audit.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, saved.getId(),
                ContentAuditEventType.DRAFT_VIDEO_HOLD_PLACED, null, null, actorId,
                ContentAuditLog.json("holdUntil", holdUntil, "reason", reason), clock.instant()));
        return saved;
    }

    @Override
    public ContentDraft clearLegalHold(UUID draftId, UUID actorId) {
        ContentDraft draft = requireDraft(draftId);
        draft.clearVideoLegalHold();
        ContentDraft saved = drafts.save(draft);
        audit.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, saved.getId(),
                ContentAuditEventType.DRAFT_VIDEO_HOLD_CLEARED, null, null, actorId,
                null, clock.instant()));
        return saved;
    }

    private ContentDraft requireDraft(UUID id) {
        return drafts.findById(id).orElseThrow(() ->
                new DraftNotFoundException("Khong tim thay draft " + id));
    }

    private void appendUpdate(ContentDraft draft, String trigger, UUID actorId) {
        audit.append(ContentAuditLog.append(draft.getBusinessId(), draft.getKocId(),
                ContentAuditLog.ENTITY_DRAFT, draft.getId(),
                ContentAuditEventType.DRAFT_VIDEO_RETENTION_UPDATED, null, null, actorId,
                ContentAuditLog.json("trigger", trigger, "deleteAfter", draft.getVideoDeleteAfter()),
                clock.instant()));
    }
}
