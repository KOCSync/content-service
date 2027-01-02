package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase.CleanupBatchResult;
import com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase.SkipReason;
import com.influencer.content.core.application.port.out.CampaignInternalStatusPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DisputeStatusPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.VideoRetentionReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DraftVideoCleanupServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T20:00:00Z");
    private static final UUID CAMPAIGN = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();

    private final InMemoryDrafts drafts = new InMemoryDrafts();
    private final PostRepositoryPort posts = mock(PostRepositoryPort.class);
    private final FileUploadServicePort uploads = mock(FileUploadServicePort.class);
    private final CampaignInternalStatusPort campaigns = mock(CampaignInternalStatusPort.class);
    private final DisputeStatusPort disputes = mock(DisputeStatusPort.class);
    private final ContentAuditLogPort audit = mock(ContentAuditLogPort.class);
    private DraftVideoCleanupService service;

    @BeforeEach
    void setUp() {
        service = new DraftVideoCleanupService(drafts, posts, uploads, campaigns, disputes, audit);
        when(campaigns.requireStatus(any())).thenReturn("COMPLETED");
        when(disputes.hasActiveDispute(any())).thenReturn(false);
        when(posts.findByCampaignIdAndKocId(any(), any())).thenReturn(List.of());
        when(uploads.legacyFileId(any())).thenReturn(Optional.empty());
    }

    /** Bản nháp có tệp upload-service, hạn xoá = NOW - 1 giây. */
    private ContentDraft dueDraft(UUID campaignId, UUID fileId) {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), campaignId, null, UUID.randomUUID(), KOC, 1,
                "https://api.cloudinary.com/v1_1/demo/video/download?x=1", DraftStatus.APPROVED,
                NOW.minus(Duration.ofDays(120)), null, 0, null, NOW.minus(Duration.ofDays(91)),
                NOW.minusSeconds(1), VideoRetentionReason.INACTIVITY, null, null);
        if (fileId != null) {
            d.referenceUpload(fileId);
        }
        drafts.save(d);
        return d;
    }

    private CleanupBatchResult run(boolean enforce) {
        return service.cleanupNextBatch(NOW, null, 100, enforce, new HashMap<>());
    }

    private static PublishedPost post(PostStatus status, Instant finalVerifiedAt) {
        return PublishedPost.restore(UUID.randomUUID(), UUID.randomUUID(), CAMPAIGN, UUID.randomUUID(), KOC,
                PlatformType.TIKTOK, null, "https://www.tiktok.com/@a/video/1", null, status,
                NOW.minus(Duration.ofDays(40)), finalVerifiedAt);
    }

    @Test
    void enforce_campaignEnded_noHold_deletesViaUploadServiceAndMarksDraft() {
        UUID fileId = UUID.randomUUID();
        ContentDraft d = dueDraft(CAMPAIGN, fileId);

        CleanupBatchResult r = run(true);

        assertThat(r.scanned()).isEqualTo(1);
        assertThat(r.removed()).isEqualTo(1);
        assertThat(r.failed()).isZero();
        assertThat(r.lastId()).isEqualTo(d.getId());
        verify(uploads).deleteDraftFile(fileId);
        assertThat(drafts.byId.get(d.getId()).getVideoDeletedAt()).isEqualTo(NOW);
        ArgumentCaptor<ContentAuditLog> log = ArgumentCaptor.forClass(ContentAuditLog.class);
        verify(audit).append(log.capture());
        assertThat(log.getValue().getEventType()).isEqualTo(ContentAuditEventType.DRAFT_VIDEO_CLEANUP);
        assertThat(log.getValue().getPayloadSummary()).contains(fileId.toString()).contains("INACTIVITY");
    }

    @Test
    void enforce_runTwice_isIdempotent() {
        UUID fileId = UUID.randomUUID();
        dueDraft(CAMPAIGN, fileId);

        run(true);
        CleanupBatchResult second = run(true);

        assertThat(second.scanned()).isZero();
        verify(uploads, times(1)).deleteDraftFile(fileId);
        verify(audit, times(1)).append(any());
    }

    @Test
    void dryRun_countsButNeverDeletes() {
        ContentDraft d = dueDraft(CAMPAIGN, UUID.randomUUID());

        CleanupBatchResult r = run(false);

        assertThat(r.removed()).isZero();
        assertThat(r.wouldRemove()).isEqualTo(1);
        verify(uploads, never()).deleteDraftFile(any());
        verify(audit, never()).append(any());
        assertThat(drafts.byId.get(d.getId()).isVideoDeleted()).isFalse();
    }

    @ParameterizedTest(name = "campaign {0} → giữ file")
    @ValueSource(strings = {"DRAFT", "READY_TO_RECRUIT", "ACTIVE"})
    void campaignStillRunning_keepsFile(String status) {
        when(campaigns.requireStatus(CAMPAIGN)).thenReturn(status);
        dueDraft(CAMPAIGN, UUID.randomUUID());

        CleanupBatchResult r = run(true);

        assertThat(r.removed()).isZero();
        assertThat(r.skipped()).containsEntry(SkipReason.CAMPAIGN_RUNNING, 1);
        verify(uploads, never()).deleteDraftFile(any());
        verify(disputes, never()).hasActiveDispute(any());
    }

    @ParameterizedTest(name = "campaign {0} → được xoá")
    @ValueSource(strings = {"COMPLETED", "CANCELLED", " cancelled "})
    void campaignTerminal_allowsDelete(String status) {
        when(campaigns.requireStatus(CAMPAIGN)).thenReturn(status);
        dueDraft(CAMPAIGN, UUID.randomUUID());

        assertThat(run(true).removed()).isEqualTo(1);
    }

    @Test
    void campaignStatusUnavailableOrBlank_keepsFile() {
        UUID other = UUID.randomUUID();
        when(campaigns.requireStatus(CAMPAIGN))
                .thenThrow(new VerificationTemporarilyUnavailableException("down", null));
        when(campaigns.requireStatus(other)).thenReturn(" ");
        dueDraft(CAMPAIGN, UUID.randomUUID());
        dueDraft(other, UUID.randomUUID());

        CleanupBatchResult r = run(true);

        assertThat(r.removed()).isZero();
        assertThat(r.skipped()).containsEntry(SkipReason.CAMPAIGN_STATUS_UNAVAILABLE, 2);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void openDispute_keepsFile() {
        when(disputes.hasActiveDispute(CAMPAIGN)).thenReturn(true);
        dueDraft(CAMPAIGN, UUID.randomUUID());

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.DISPUTE_OPEN, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void disputeServiceUnavailable_keepsFile() {
        when(disputes.hasActiveDispute(CAMPAIGN))
                .thenThrow(new VerificationTemporarilyUnavailableException("not configured", null));
        dueDraft(CAMPAIGN, UUID.randomUUID());

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.DISPUTE_STATUS_UNAVAILABLE, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void legalHoldStillActive_keepsFile() {
        ContentDraft d = dueDraft(CAMPAIGN, UUID.randomUUID());
        d.placeVideoLegalHold(NOW.plus(Duration.ofDays(10)), "Tranh chấp bản quyền", NOW.minusSeconds(60));
        drafts.save(d);
        drafts.ignoreHoldFilter = true;   // giả lập query trả nhầm: service vẫn phải kiểm lại

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.LEGAL_HOLD, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void legalHoldExpired_allowsDelete() {
        ContentDraft d = dueDraft(CAMPAIGN, UUID.randomUUID());
        d.placeVideoLegalHold(NOW, "Hết hạn giữ đúng lúc chạy", NOW.minus(Duration.ofDays(5)));
        drafts.save(d);

        assertThat(run(true).removed()).isEqualTo(1);
    }

    @Test
    void postNotFinalVerified_keepsFile() {
        when(posts.findByCampaignIdAndKocId(CAMPAIGN, KOC)).thenReturn(List.of(
                post(PostStatus.VERIFIED, NOW.minus(Duration.ofDays(1))),
                post(PostStatus.VERIFIED, null)));
        dueDraft(CAMPAIGN, UUID.randomUUID());

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.FINAL_VERIFY_PENDING, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void postPendingCheck_keepsFile() {
        when(posts.findByCampaignIdAndKocId(CAMPAIGN, KOC)).thenReturn(List.of(post(PostStatus.PENDING_CHECK, null)));
        dueDraft(CAMPAIGN, UUID.randomUUID());

        assertThat(run(true).skipped()).containsEntry(SkipReason.FINAL_VERIFY_PENDING, 1);
    }

    @Test
    void postsFinalVerifiedOrInvalid_allowDelete() {
        when(posts.findByCampaignIdAndKocId(CAMPAIGN, KOC)).thenReturn(List.of(
                post(PostStatus.VERIFIED, NOW.minus(Duration.ofDays(1))),
                post(PostStatus.INVALID, null)));
        dueDraft(CAMPAIGN, UUID.randomUUID());

        assertThat(run(true).removed()).isEqualTo(1);
    }

    @Test
    void deleteFails_notMarked_retriedNextRun() {
        UUID fileId = UUID.randomUUID();
        ContentDraft d = dueDraft(CAMPAIGN, fileId);
        doThrow(new VerificationTemporarilyUnavailableException("upload-service 503", null))
                .when(uploads).deleteDraftFile(fileId);

        CleanupBatchResult r = run(true);

        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.failures()).extracting(f -> f.draftId()).containsExactly(d.getId());
        assertThat(r.failures().get(0).reason()).contains("503");
        assertThat(drafts.byId.get(d.getId()).isVideoDeleted()).isFalse();
        verify(audit, never()).append(any());

        org.mockito.Mockito.reset(uploads);
        when(uploads.legacyFileId(any())).thenReturn(Optional.empty());
        assertThat(run(true).removed()).isEqualTo(1);
        assertThat(drafts.byId.get(d.getId()).isVideoDeleted()).isTrue();
    }

    @Test
    void legacyCloudinaryMediaUrl_resolvesFileId() {
        UUID legacy = UUID.randomUUID();
        ContentDraft d = dueDraft(CAMPAIGN, null);
        when(uploads.legacyFileId(d.getMediaUrl())).thenReturn(Optional.of(legacy));

        assertThat(run(true).removed()).isEqualTo(1);
        verify(uploads).deleteDraftFile(legacy);
    }

    @Test
    void noResolvableFile_skipped() {
        dueDraft(CAMPAIGN, null);

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.NO_FILE, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void campaignCheckedOncePerRun() {
        for (int i = 0; i < 3; i++) {
            dueDraft(CAMPAIGN, UUID.randomUUID());
        }
        Map<UUID, Optional<SkipReason>> cache = new HashMap<>();

        CleanupBatchResult r = service.cleanupNextBatch(NOW, null, 2, true, cache);
        CleanupBatchResult r2 = service.cleanupNextBatch(NOW, r.lastId(), 2, true, cache);

        assertThat(r.removed() + r2.removed()).isEqualTo(3);
        verify(campaigns, times(1)).requireStatus(CAMPAIGN);
        verify(disputes, times(1)).hasActiveDispute(CAMPAIGN);
    }

    @Test
    void notYetDue_notTouched() {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), CAMPAIGN, null, UUID.randomUUID(), KOC, 1,
                "https://x", DraftStatus.APPROVED, NOW, null, 0, null, NOW, NOW.plusSeconds(1),
                VideoRetentionReason.INACTIVITY, null, null);
        d.referenceUpload(UUID.randomUUID());
        drafts.save(d);

        assertThat(run(true).scanned()).isZero();
        verify(uploads, never()).deleteDraftFile(any());
    }

    private ContentDraft notDueDraft(UUID fileId) {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), CAMPAIGN, null, UUID.randomUUID(), KOC, 2,
                "https://x", DraftStatus.APPROVED, NOW, null, 0, null, NOW, NOW.plus(Duration.ofDays(20)),
                VideoRetentionReason.INACTIVITY, null, null);
        d.referenceUpload(fileId);
        drafts.save(d);
        return d;
    }

    @Test
    void sharedFile_otherDraftNotDueOrOnHold_keepsFile() {
        UUID fileId = UUID.randomUUID();
        dueDraft(CAMPAIGN, fileId);
        notDueDraft(fileId);

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.SHARED_FILE_RETAINED, 1);
        verify(uploads, never()).deleteDraftFile(any());

        UUID file2 = UUID.randomUUID();
        drafts.byId.clear();
        dueDraft(CAMPAIGN, file2);
        ContentDraft held = dueDraft(CAMPAIGN, file2);
        held.placeVideoLegalHold(NOW.plus(Duration.ofDays(3)), "Bằng chứng khiếu nại", NOW.minusSeconds(5));
        CleanupBatchResult r2 = run(true);
        assertThat(r2.removed()).isZero();
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void sharedFile_allDue_deletedOnceAndAllDraftsMarked() {
        UUID fileId = UUID.randomUUID();
        ContentDraft a = dueDraft(CAMPAIGN, fileId);
        ContentDraft b = dueDraft(CAMPAIGN, fileId);

        CleanupBatchResult r = run(true);

        assertThat(r.removed()).isEqualTo(1);
        verify(uploads, times(1)).deleteDraftFile(fileId);
        assertThat(drafts.byId.get(a.getId()).isVideoDeleted()).isTrue();
        assertThat(drafts.byId.get(b.getId()).isVideoDeleted()).isTrue();
        verify(audit, times(2)).append(any());
    }

    @Test
    void holdPlacedAfterBatchRead_rereadKeepsFile() {
        ContentDraft d = dueDraft(CAMPAIGN, UUID.randomUUID());
        ContentDraft fresh = ContentDraft.restore(d.getId(), CAMPAIGN, null, d.getBusinessId(), KOC, 1,
                d.getMediaUrl(), DraftStatus.APPROVED, d.getSubmittedAt(), null, 0, null,
                d.getVideoLastActivityAt(), d.getVideoDeleteAfter(), VideoRetentionReason.INACTIVITY,
                NOW.plus(Duration.ofDays(7)), "Admin vừa giữ");
        fresh.referenceUpload(d.getUploadFileId());
        drafts.reread.put(d.getId(), fresh);

        CleanupBatchResult r = run(true);

        assertThat(r.skipped()).containsEntry(SkipReason.LEGAL_HOLD, 1);
        verify(uploads, never()).deleteDraftFile(any());
    }

    @Test
    void errorOnOneDraft_doesNotBlockOthers() {
        ContentDraft bad = dueDraft(CAMPAIGN, UUID.randomUUID());
        dueDraft(CAMPAIGN, UUID.randomUUID());
        dueDraft(CAMPAIGN, UUID.randomUUID());
        drafts.reread.put(bad.getId(), bad);
        drafts.failOnRead = new IllegalStateException("db timeout");

        CleanupBatchResult r = run(true);

        assertThat(r.scanned()).isEqualTo(3);
        assertThat(r.removed()).isEqualTo(2);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.failures()).extracting(f -> f.draftId()).containsExactly(bad.getId());
    }

    /** findDueVideos giả lập đúng điều kiện query SQL. */
    static final class InMemoryDrafts implements DraftRepositoryPort {
        final Map<UUID, ContentDraft> byId = new HashMap<>();
        boolean ignoreHoldFilter;

        @Override
        public ContentDraft save(ContentDraft draft) {
            byId.put(draft.getId(), draft);
            return draft;
        }

        @Override
        public List<ContentDraft> findDueVideos(Instant now, UUID lastId, int limit) {
            return byId.values().stream()
                    .filter(d -> !d.isVideoDeleted())
                    .filter(d -> d.getUploadFileId() != null
                            || d.getMediaUrl().startsWith("https://api.cloudinary.com/"))
                    .filter(d -> d.getVideoDeleteAfter() != null && !d.getVideoDeleteAfter().isAfter(now))
                    .filter(d -> ignoreHoldFilter || d.getVideoLegalHoldUntil() == null
                            || !d.getVideoLegalHoldUntil().isAfter(now))
                    .filter(d -> lastId == null || d.getId().compareTo(lastId) > 0)
                    .sorted(Comparator.comparing(ContentDraft::getId))
                    .limit(limit)
                    .toList();
        }

        /** findById trả bản "đọc lại" — test có thể thay để giả lập luồng khác vừa sửa. */
        final Map<UUID, ContentDraft> reread = new HashMap<>();
        RuntimeException failOnRead;

        @Override public Optional<ContentDraft> findById(UUID id) {
            if (failOnRead != null && reread.containsKey(id)) throw failOnRead;
            return Optional.ofNullable(reread.getOrDefault(id, byId.get(id)));
        }

        @Override
        public List<ContentDraft> findByUploadFileId(UUID fileId) {
            return byId.values().stream().filter(d -> fileId.equals(d.getUploadFileId())).toList();
        }

        @Override
        public int markVideoDeleted(java.util.Collection<UUID> ids, Instant at) {
            int n = 0;
            for (UUID id : ids) {
                ContentDraft d = byId.get(id);
                if (d != null && !d.isVideoDeleted()) {
                    d.markVideoDeleted(at);
                    n++;
                }
            }
            return n;
        }
        @Override public List<ContentDraft> findByCampaignIdAndKocId(UUID c, UUID k) { return new ArrayList<>(); }
        @Override public List<ContentDraft> findByCampaignId(UUID c) { return new ArrayList<>(); }
        @Override public List<ContentDraft> findByBusinessId(UUID b) { return new ArrayList<>(); }
        @Override public List<ContentDraft> findByBusinessIdAndCampaignId(UUID b, UUID c) { return new ArrayList<>(); }
        @Override public boolean hasUnownedDrafts(UUID c) { return false; }
        @Override public void assignUnownedDrafts(UUID c, UUID b) { }
        @Override public List<ContentDraft> findByKocId(UUID k) { return new ArrayList<>(); }
        @Override public List<ContentDraft> findByTaskId(UUID t) { return new ArrayList<>(); }
        @Override public List<ContentDraft> findAll() { return new ArrayList<>(byId.values()); }
        @Override public int findMaxVersion(UUID c, UUID k) { return 0; }
        @Override public boolean existsSubmitted(UUID c, UUID k) { return false; }
    }
}
