package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retention policy video draft — cleanup chỉ xoá video nào:
 * APPROVED + nộp trước cutoff + còn file. Draft khác status,
 * nộp gần đây, hoặc file-loại khỏi DB bị giữ nguyên.
 */
class DraftVideoCleanupServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    private final FakeDraftRepo drafts = new FakeDraftRepo();
    private final FakeFileStoragePort fileStorage = new FakeFileStoragePort();
    private final FakeAuditLog auditLog = new FakeAuditLog();

    private DraftVideoCleanupService service() {
        return new DraftVideoCleanupService(drafts, fileStorage, auditLog);
    }

    @Test
    void cleanup_xoaMoiTrangThaiKhiDeadlineQuaHan() {
        ContentDraft quaHan = approvedWithVideo(NOW.minusSeconds(40L * 24 * 3600), "old.mp4");
        ContentDraft moi = approvedWithVideo(NOW, "new.mp4");
        ContentDraft chuaApproved = submittedWithVideo(NOW.minusSeconds(40L * 24 * 3600), "s.mp4");

        int removed = service().cleanupNextBatch(NOW, null, 500, true).removed();

        assertThat(removed).isEqualTo(2);
        assertThat(fileStorage.deleted).containsExactlyInAnyOrder(
                quaHan.getId() + "/old.mp4", chuaApproved.getId() + "/s.mp4");
        assertThat(drafts.rows.get(quaHan.getId()).hasVideo()).isFalse();
        assertThat(drafts.rows.get(moi.getId()).hasVideo()).isTrue();
        assertThat(drafts.rows.get(chuaApproved.getId()).hasVideo()).isFalse();
    }

    @Test
    void cleanup_khongCoVideoQuaHan_tra0() {
        approvedWithVideo(NOW, "new.mp4");

        assertThat(service().cleanupNextBatch(NOW, null, 500, true).removed()).isZero();
        assertThat(fileStorage.deleted).isEmpty();
    }

    @Test
    void cleanup_dryRunKhongXoa() {
        ContentDraft due = approvedWithVideo(NOW.minusSeconds(40L * 24 * 3600), "due.mp4");

        var result = service().cleanupNextBatch(NOW, null, 500, false);

        assertThat(result.scanned()).isEqualTo(1);
        assertThat(result.removed()).isZero();
        assertThat(drafts.rows.get(due.getId()).hasVideo()).isTrue();
        assertThat(fileStorage.deleted).isEmpty();
    }

    @Test
    void cleanup_loiMotVideoKhongDungBatch() {
        ContentDraft failed = approvedWithVideo(NOW.minusSeconds(40L * 24 * 3600), "fail.mp4");
        ContentDraft ok = approvedWithVideo(NOW.minusSeconds(41L * 24 * 3600), "ok.mp4");
        fileStorage.failPath = failed.getVideoFilePath();

        var result = service().cleanupNextBatch(NOW, null, 500, true);

        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.removed()).isEqualTo(1);
        assertThat(drafts.rows.get(failed.getId()).hasVideo()).isTrue();
        assertThat(drafts.rows.get(ok.getId()).hasVideo()).isFalse();
    }

    @Test
    void deadline_hoatDongGiaHanNhungKhongVuotTriggerSomHon() {
        ContentDraft draft = baseDraftWithVideo(NOW, "policy.mp4");
        draft.recordVideoActivity(NOW.plusSeconds(10), java.time.Duration.ofDays(90));
        assertThat(draft.getVideoDeleteAfter()).isEqualTo(NOW.plusSeconds(10).plus(java.time.Duration.ofDays(90)));

        Instant terminalDeadline = NOW.plus(java.time.Duration.ofDays(30));
        draft.scheduleVideoDeletion(terminalDeadline,
                com.influencer.content.core.domain.model.VideoRetentionReason.CAMPAIGN_TERMINAL);
        draft.recordVideoActivity(NOW.plus(java.time.Duration.ofDays(20)), java.time.Duration.ofDays(90));

        assertThat(draft.getVideoDeleteAfter()).isEqualTo(terminalDeadline);
        assertThat(draft.getVideoRetentionReason())
                .isEqualTo(com.influencer.content.core.domain.model.VideoRetentionReason.CAMPAIGN_TERMINAL);
    }

    @Test
    void cleanup_legalHoldConHanBiBoQua() {
        ContentDraft held = approvedWithVideo(NOW.minus(java.time.Duration.ofDays(40)), "held.mp4");
        held.placeVideoLegalHold(NOW.plus(java.time.Duration.ofDays(5)), "dispute", NOW);
        drafts.save(held);

        assertThat(service().cleanupNextBatch(NOW, null, 500, true).removed()).isZero();
        assertThat(held.hasVideo()).isTrue();
    }

    private ContentDraft approvedWithVideo(Instant submittedAt, String file) {
        ContentDraft draft = baseDraftWithVideo(submittedAt, file);
        draft.applyDecision(com.influencer.content.core.domain.model.FeedbackDecision.APPROVED);
        drafts.save(draft);
        return draft;
    }

    private ContentDraft submittedWithVideo(Instant submittedAt, String file) {
        ContentDraft draft = baseDraftWithVideo(submittedAt, file);
        drafts.save(draft);
        return draft;
    }

    private ContentDraft baseDraftWithVideo(Instant submittedAt, String file) {
        ContentDraft draft = ContentDraft.create(CAMPAIGN_ID, null, null,
                UUID.randomUUID(), 1, "https://cdn.example.com/d.mp4", submittedAt);
        draft.storeVideo(draft.getId() + "/" + file, 100);
        draft.recordVideoActivity(submittedAt, java.time.Duration.ofDays(30));
        return draft;
    }

    private static final class FakeDraftRepo implements DraftRepositoryPort {
        @Override public boolean hasUnownedDrafts(UUID campaignId) { return false; }
        @Override public void assignUnownedDrafts(UUID campaignId, UUID businessId) {
            throw new UnsupportedOperationException();
        }
        final Map<UUID, ContentDraft> rows = new HashMap<>();

        @Override public ContentDraft save(ContentDraft draft) { rows.put(draft.getId(), draft); return draft; }
        @Override public Optional<ContentDraft> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public List<ContentDraft> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) { return List.of(); }
        @Override public List<ContentDraft> findByCampaignId(UUID campaignId) { return List.of(); }
        @Override public List<ContentDraft> findByBusinessId(UUID businessId) { return List.of(); }
        @Override public List<ContentDraft> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) { return List.of(); }
        @Override public List<ContentDraft> findByKocId(UUID kocId) { return List.of(); }
        @Override public List<ContentDraft> findAll() { return new ArrayList<>(rows.values()); }
        @Override public int findMaxVersion(UUID campaignId, UUID kocId) { return 0; }
        @Override public boolean existsSubmitted(UUID campaignId, UUID kocId) { return false; }
        @Override public List<ContentDraft> findDueVideos(Instant now, UUID lastId, int limit) {
            return rows.values().stream()
                    .filter(d -> d.getVideoDeleteAfter() != null && !d.getVideoDeleteAfter().isAfter(now))
                    .filter(d -> d.getVideoLegalHoldUntil() == null || !d.getVideoLegalHoldUntil().isAfter(now))
                    .filter(ContentDraft::hasVideo)
                    .filter(d -> lastId == null || d.getId().compareTo(lastId) > 0)
                    .sorted(java.util.Comparator.comparing(ContentDraft::getId))
                    .limit(limit)
                    .toList();
        }
        @Override public List<ContentDraft> findByTaskId(UUID taskId) { return List.of(); }
    }

    private static final class FakeFileStoragePort implements FileStoragePort {
        final List<String> deleted = new ArrayList<>();
        String failPath;

        @Override public String save(String path, java.io.InputStream data, long length) { return path; }
        @Override public String getSignedUrl(String path, java.time.Duration ttl) { return "https://minio.local/" + path; }
        @Override public void delete(String path) {
            if (path.equals(failPath)) throw new IllegalStateException("storage unavailable");
            deleted.add(path);
        }
        @Override public java.io.InputStream open(String path) { return new java.io.ByteArrayInputStream(new byte[0]); }
        @Override public String presignPutUrl(String path, java.time.Duration ttl, String contentType) { return null; }
        @Override public FileStoragePort.StoredObjectInfo head(String path) { return null; }
    }

    private static final class FakeAuditLog implements com.influencer.content.core.application.port.out.ContentAuditLogPort {
        final java.util.ArrayList<com.influencer.content.core.domain.model.ContentAuditLog> logs = new java.util.ArrayList<>();
        @Override public void append(com.influencer.content.core.domain.model.ContentAuditLog log) { logs.add(log); }
    }
}
