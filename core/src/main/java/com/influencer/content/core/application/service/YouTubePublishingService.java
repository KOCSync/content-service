package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.*;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.application.port.out.YouTubeQueuePort.Job;
import com.influencer.content.core.domain.exception.*;
import com.influencer.content.core.domain.model.*;
import java.time.*;
import java.util.*;

/** Durable upload state machine. Persist the provider session before ever sending video bytes. */
public final class YouTubePublishingService {
    private final ManageDraftUseCase drafts;
    private final ManagePostUseCase posts;
    private final PostRepositoryPort postRepository;
    private final CampaignAgreementPort agreements;
    private final KocResolvePort kocs;
    private final YouTubeQueuePort queue;
    private final YouTubeGatewayPort provider;
    private final YouTubeDraftMediaPort media;
    private final Clock clock;
    private final boolean enabled;
    private final CampaignOpenGuard campaignGuard;
    private final CampaignInternalStatusPort campaignStatuses;

    /** Campaign đã dừng / kết thúc: job chưa tải video lên bị huỷ (FAILED + lý do này, không thử lại). */
    public static final String CAMPAIGN_CLOSED = "CAMPAIGN_CLOSED";
    /** Campaign đã đóng nhưng chưa hỏi lại được phiên tải dở (YouTube lỗi tạm): hẹn lại, không gửi thêm byte. */
    public static final String CAMPAIGN_CLOSED_PROBE_FAILED = "CAMPAIGN_CLOSED_PROBE_FAILED";
    /** Chưa đọc được trạng thái campaign: giữ job, hẹn lại, không tải lên, không tính vào số lần lỗi. */
    public static final String CAMPAIGN_STATUS_UNAVAILABLE = "CAMPAIGN_STATUS_UNAVAILABLE";
    static final long CAMPAIGN_STATUS_RETRY_SECONDS = 60;
    private static final Set<String> CLOSED_CAMPAIGN = Set.of("CANCELLED", "COMPLETED");

    public YouTubePublishingService(ManageDraftUseCase drafts, ManagePostUseCase posts, PostRepositoryPort postRepository,
            CampaignAgreementPort agreements, KocResolvePort kocs, YouTubeQueuePort queue,
            YouTubeGatewayPort provider, YouTubeDraftMediaPort media, Clock clock, boolean enabled,
            CampaignOpenGuard campaignGuard, CampaignInternalStatusPort campaignStatuses) {
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.campaignStatuses = java.util.Objects.requireNonNull(campaignStatuses, "campaignStatuses");
        this.drafts = drafts; this.posts = posts; this.postRepository = postRepository; this.agreements = agreements;
        this.kocs = kocs; this.queue = queue; this.provider = provider; this.media = media; this.clock = clock; this.enabled = enabled;
    }
    private void requireEnabled() { if (!enabled) throw new YouTubeGatewayPort.Failure("PUBLISHING_DISABLED", null); }
    public Optional<Job> find(UUID user, UUID draft) {
        requireEnabled(); var owned = drafts.getById(null, user, true, draft);
        return queue.findByDraft(draft).filter(j -> j.kocId().equals(owned.getKocId()));
    }
    public Job start(UUID user, UUID draftId, UUID account, YouTubeGatewayPort.Settings settings) {
        requireEnabled();
        campaignGuard.assertOpen(drafts.getById(null, user, true, draftId).getCampaignId());
        var draft = approved(user, draftId);
        var existing = queue.findByDraft(draftId);
        if (existing.isPresent()) return existing.get();
        if (account == null || settings == null || !settings.consent() || settings.title() == null
                || settings.title().isBlank() || settings.title().length() > 100 || settings.description() == null
                || settings.description().length() > 5000 || settings.privacy() == null
                || !Set.of("private", "unlisted", "public").contains(settings.privacy())) throw new BadRequestException("Thông tin đăng YouTube không hợp lệ");
        var preview = drafts.preview(draft);
        if (preview == null || !"video/mp4".equals(preview.contentType()) || preview.size() <= 0 || preview.size() > 100L * 1024 * 1024) {
            throw new BadRequestException("Cần bản nháp video MP4 hợp lệ, tối đa 100 MB");
        }
        provider.check(draft.getKocId(), account);
        var post = postRepository.findByDraftIdAndPlatform(draftId, PlatformType.YOUTUBE)
                .orElseGet(() -> posts.publish(user, new ManagePostUseCase.PublishCommand(draftId, PlatformType.YOUTUBE)));
        if (post.getPostUrl() != null && !post.getPostUrl().isBlank()) throw new ConflictException("Bản nháp đã có bài YouTube được xác nhận");
        Instant now = clock.instant();
        var job = new Job(UUID.randomUUID(), draftId, draft.getCampaignId(), user, draft.getKocId(), account, post.getId(),
                settings, preview.size(), fingerprint(draft, preview.size()), "QUEUED", null, 0, null, 0, now, null, null, now, now);
        queue.enqueue(job);
        return queue.findByDraft(draftId).orElseThrow();
    }
    public Job retry(UUID user, UUID draftId) {
        var job = find(user, draftId).orElseThrow(() -> new BadRequestException("Không có yêu cầu đăng YouTube"));
        campaignGuard.assertOpen(job.campaignId());
        approved(user, draftId); provider.check(job.kocId(), job.accountId());
        if ("FAILED".equals(job.status()) && "COMPLIANCE_FAILED".equals(job.error())) {
            if (job.videoId() != null || job.sessionUrl() != null || job.offset() != 0) {
                throw new ConflictException("Cần kiểm tra phiên tải YouTube trước khi thử lại");
            }
            var post = postRepository.findById(job.postId()).orElseThrow();
            if (post.getPostUrl() != null) {
                throw new ConflictException("Bản nháp đã có bài YouTube được xác nhận");
            }
            if (post.getStatus() == PostStatus.INVALID) {
                post = posts.republish(user, job.postId(), new ManagePostUseCase.RepublishCommand());
            }
            if (post.getStatus() != PostStatus.VERIFIED) {
                throw new ConflictException("Bài đăng còn lỗi kiểm duyệt cần được xử lý");
            }
        }
        if (!queue.retry(job.id(), job.kocId(), clock.instant())) throw new ConflictException("Yêu cầu chưa thể thử lại");
        return queue.findByDraft(draftId).orElseThrow();
    }
    private ContentDraft approved(UUID user, UUID id) {
        var d = drafts.getById(null, user, true, id);
        if (d.getStatus() != DraftStatus.APPROVED) throw new ConflictException("Bản nháp chưa được duyệt");
        if (!d.getKocId().equals(kocs.resolveKocId(user)) || !agreements.existsJoined(d.getCampaignId(), d.getKocId())) {
            throw new OperationNotPermittedException("KOC chưa tham gia chiến dịch");
        }
        return d;
    }
    public boolean runOne() {
        if (!enabled) return false;
        var due = queue.claim(clock.instant()); if (due.isEmpty()) return false;
        var j = due.get();
        // Chưa có video trên YouTube: kiểm campaign trước mọi bước (kể cả phiên tải dở). Đã có videoId thì
        // video đã nằm trên kênh KOC — để job hoàn tất/xác nhận như cũ.
        if (j.videoId() == null && stoppedBecauseCampaignClosed(j)) return true;
        try {
            var draft = approved(j.userId(), j.draftId());
            if (j.videoId() == null) {
                var preview = drafts.preview(draft);
                if (preview == null || preview.size() != j.size() || !fingerprint(draft, preview.size()).equals(j.fingerprint())) {
                    save(j, "FAILED", j.sessionUrl(), j.offset(), j.videoId(), 0, clock.instant(), "DRAFT_CHANGED"); return true;
                }
            }
            var reservedPost = postRepository.findById(j.postId()).orElseThrow();
            if (reservedPost.getStatus() == PostStatus.INVALID) {
                save(j, "FAILED", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), "COMPLIANCE_FAILED");
                return true;
            }
            if (reservedPost.getStatus() != PostStatus.VERIFIED) {
                save(j, "QUEUED", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant().plusSeconds(15), "COMPLIANCE_PENDING");
                return true;
            }
            if (j.videoId() != null) {
                var video = provider.status(j.kocId(), j.accountId(), j.videoId());
                if (!"READY".equals(video.processing())) {
                    int polls = j.failures() + 1;
                    save(j, polls >= 20 ? "ACTION_REQUIRED" : "PROCESSING", j.sessionUrl(), j.offset(), j.videoId(), polls,
                            clock.instant().plusSeconds(Math.min(300, 15L << Math.min(polls, 5))), polls >= 20 ? "PROCESSING_DELAY" : null);
                } else if ("private".equals(video.privacy())) {
                    save(j, "UPLOADED_PRIVATE", j.sessionUrl(), j.offset(), j.videoId(), 0, clock.instant().plusSeconds(30), null);
                } else if (Set.of("public", "unlisted").contains(video.privacy())) {
                    var post = postRepository.findById(j.postId()).orElseThrow();
                    String url = "https://www.youtube.com/watch?v=" + j.videoId();
                    if (post.getPostUrl() == null || post.getPostUrl().isBlank()) {
                        posts.confirmPublishFromJob(j.userId(), j.postId(), new ManagePostUseCase.ConfirmPublishCommand(url));
                    } else if (!url.equals(post.getPostUrl())) throw new ConflictException("Bài đã được xác nhận bằng URL khác");
                    save(j, "PUBLISHED", null, j.size(), j.videoId(), 0, clock.instant(), null);
                } else throw new YouTubeGatewayPort.Failure("INVALID_PROVIDER_RESPONSE", null);
            } else if (j.sessionUrl() == null) {
                String session = provider.initiate(j.kocId(), j.accountId(), j.settings(), j.size());
                save(j, "UPLOADING", session, 0, null, 0, clock.instant(), null);
            } else {
                var p = provider.probe(j.kocId(), j.accountId(), j.sessionUrl(), j.size());
                if (p.videoId() == null) {
                    if (p.offset() < 0 || p.offset() >= j.size()) throw new YouTubeGatewayPort.Failure("INVALID_PROVIDER_RESPONSE", null);
                    int length = (int) Math.min(8L * 1024 * 1024, j.size() - p.offset());
                    byte[] chunk = media.read(draft, p.offset(), length);
                    p = provider.upload(j.kocId(), j.accountId(), j.sessionUrl(), j.size(), p.offset(), chunk);
                }
                if (p.offset() < 0 || p.offset() > j.size() || (p.videoId() != null && !p.videoId().matches("[A-Za-z0-9_-]{11}"))) {
                    throw new YouTubeGatewayPort.Failure("INVALID_PROVIDER_RESPONSE", null);
                }
                save(j, p.videoId() == null ? "UPLOADING" : "PROCESSING", j.sessionUrl(), p.offset(), p.videoId(), 0, clock.instant(), null);
            }
        } catch (YouTubeGatewayPort.Failure e) {
            if (e.code().startsWith("QUOTA_")) {
                Instant reset = e.retryAt() == null ? nextReset(clock.instant()) : e.retryAt();
                save(j, "WAITING_QUOTA", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), reset.plusSeconds(5), e.code());
            } else if (Set.of("REAUTH_REQUIRED", "PERMISSION_REQUIRED", "KYC_REQUIRED", "PUBLISHING_DISABLED").contains(e.code())) {
                save(j, "NEEDS_REAUTH", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), e.code());
            } else if ("SESSION_EXPIRED".equals(e.code())) {
                save(j, "UNCERTAIN", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), e.code());
            } else if (Set.of("UPSTREAM_TEMPORARY", "RATE_LIMIT", "INVALID_PROVIDER_RESPONSE").contains(e.code())) retryLater(j, e.code());
            else save(j, "FAILED", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), e.code());
        } catch (OperationNotPermittedException e) {
            save(j, "NEEDS_REAUTH", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), "KYC_OR_MEMBERSHIP_REQUIRED");
        } catch (SocialAccountActionRequiredException e) {
            save(j, "NEEDS_REAUTH", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), "REAUTH_REQUIRED");
        } catch (ConflictException | BadRequestException e) {
            // A known video must only resume finalization. Stop a persistent conflict
            // for review instead of repeatedly reclaiming the legacy FAILED state.
            save(j, j.videoId() == null ? "FAILED" : "ACTION_REQUIRED", j.sessionUrl(), j.offset(), j.videoId(),
                    j.failures(), clock.instant(), j.videoId() == null ? "DRAFT_OR_POST_CONFLICT" : "FINALIZATION_CONFLICT");
        } catch (RuntimeException e) { retryLater(j, "SERVICE_UNAVAILABLE"); }
        return true;
    }
    /**
     * true = đã ghi trạng thái job (huỷ vì campaign đóng, hoặc hẹn lại vì chưa đọc được trạng thái).
     * Không gọi được campaign-service thì KHÔNG tải lên và KHÔNG tăng failures (không tự chuyển ACTION_REQUIRED).
     */
    private boolean stoppedBecauseCampaignClosed(Job j) {
        String status;
        try {
            status = campaignStatuses.requireStatus(j.campaignId());
        } catch (RuntimeException e) {
            save(j, j.status(), j.sessionUrl(), j.offset(), j.videoId(), j.failures(),
                    clock.instant().plusSeconds(CAMPAIGN_STATUS_RETRY_SECONDS), CAMPAIGN_STATUS_UNAVAILABLE);
            return true;
        }
        if (status == null || !CLOSED_CAMPAIGN.contains(status.trim().toUpperCase(Locale.ROOT))) {
            return false;
        }
        if (j.sessionUrl() != null) {
            // Phiên tải dở: chunk cuối có thể đã tới YouTube mà mất phản hồi. Hỏi lại phiên (không gửi byte);
            // nếu đã có video thì giữ videoId để job xác nhận như nhánh đã tải lên, tránh bỏ rơi video trên kênh KOC.
            try {
                var p = provider.probe(j.kocId(), j.accountId(), j.sessionUrl(), j.size());
                if (p.videoId() != null && p.videoId().matches("[A-Za-z0-9_-]{11}")
                        && p.offset() >= 0 && p.offset() <= j.size()) {
                    save(j, "PROCESSING", j.sessionUrl(), p.offset(), p.videoId(), 0, clock.instant(), null);
                    return true;
                }
            } catch (YouTubeGatewayPort.Failure e) {
                if (e.code().startsWith("QUOTA_")
                        || Set.of("UPSTREAM_TEMPORARY", "RATE_LIMIT", "INVALID_PROVIDER_RESPONSE").contains(e.code())) {
                    retryLater(j, CAMPAIGN_CLOSED_PROBE_FAILED);
                    return true;
                }
                // SESSION_EXPIRED / mất quyền...: phiên không còn dùng được → huỷ như job chưa tải
            } catch (RuntimeException e) {
                retryLater(j, CAMPAIGN_CLOSED_PROBE_FAILED);
                return true;
            }
        }
        save(j, "FAILED", j.sessionUrl(), j.offset(), j.videoId(), j.failures(), clock.instant(), CAMPAIGN_CLOSED);
        return true;
    }
    private void retryLater(Job j, String error) {
        int count = j.failures() + 1;
        save(j, count >= 8 ? "ACTION_REQUIRED" : "RETRYING", j.sessionUrl(), j.offset(), j.videoId(), count,
                clock.instant().plusSeconds(Math.min(1800, 15L << Math.min(count, 7))), error);
    }
    private void save(Job j, String status, String session, long offset, String video, int failures, Instant next, String error) {
        queue.progress(j, status, session, offset, video, failures, next, error, clock.instant());
    }
    public static Instant nextReset(Instant now) {
        return now.atZone(ZoneId.of("America/Los_Angeles")).toLocalDate().plusDays(1)
                .atStartOfDay(ZoneId.of("America/Los_Angeles")).toInstant();
    }
    private static String fingerprint(ContentDraft d, long size) {
        String source = d.getId() + ":" + d.getVersion() + ":" + size + ":" + d.getVideoFilePath() + ":" + d.getMediaUrl();
        try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(source.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
