package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.*;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.application.port.out.YouTubeQueuePort.Job;
import com.influencer.content.core.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class YouTubePublishingServiceTest {
    private final ManageDraftUseCase drafts = mock(ManageDraftUseCase.class);
    private final ManagePostUseCase posts = mock(ManagePostUseCase.class);
    private final PostRepositoryPort repository = mock(PostRepositoryPort.class);
    private final CampaignAgreementPort agreements = mock(CampaignAgreementPort.class);
    private final KocResolvePort kocs = mock(KocResolvePort.class);
    private final YouTubeQueuePort queue = mock(YouTubeQueuePort.class);
    private final YouTubeGatewayPort google = mock(YouTubeGatewayPort.class);
    private final YouTubeDraftMediaPort media = mock(YouTubeDraftMediaPort.class);
    private final Instant now = Instant.parse("2026-12-03T05:00:00Z");
    private final UUID user=UUID.randomUUID(), koc=UUID.randomUUID(), draftId=UUID.randomUUID(), account=UUID.randomUUID(), postId=UUID.randomUUID();
    private final ContentDraft draft = mock(ContentDraft.class);
    private final PublishedPost post = mock(PublishedPost.class);
    private final AtomicReference<Job> stored = new AtomicReference<>();
    private final String[] campaignStatus = {"ACTIVE"};
    private final YouTubePublishingService service = new YouTubePublishingService(drafts,posts,repository,agreements,kocs,queue,google,media,
            Clock.fixed(now,ZoneOffset.UTC),true, new CampaignOpenGuard(id -> campaignStatus[0]), this::jobCampaignStatus);
    /** Trạng thái campaign job nền đọc qua endpoint nội bộ; jobStatusError = gọi lỗi. */
    private String jobStatus = "ACTIVE";
    private RuntimeException jobStatusError;
    private int jobStatusCalls;
    private String jobCampaignStatus(UUID campaignId) {
        jobStatusCalls++;
        if (jobStatusError != null) throw jobStatusError;
        return jobStatus;
    }
    @BeforeEach void setup() {
        when(drafts.getById(null,user,true,draftId)).thenReturn(draft);
        when(draft.getId()).thenReturn(draftId); when(draft.getKocId()).thenReturn(koc);
        when(draft.getCampaignId()).thenReturn(UUID.randomUUID()); when(draft.getVersion()).thenReturn(1);
        when(draft.getStatus()).thenReturn(DraftStatus.APPROVED); when(draft.getVideoFilePath()).thenReturn("owned.mp4");
        when(drafts.preview(draft)).thenReturn(new ManageDraftUseCase.DraftPreview("https://example.test/owned","video/mp4","owned.mp4",1024));
        when(kocs.resolveKocId(user)).thenReturn(koc); when(agreements.existsJoined(any(),eq(koc))).thenReturn(true);
        when(repository.findByDraftIdAndPlatform(draftId,PlatformType.YOUTUBE)).thenReturn(Optional.of(post));
        when(repository.findById(postId)).thenReturn(Optional.of(post)); when(post.getId()).thenReturn(postId);
        when(post.getStatus()).thenReturn(PostStatus.VERIFIED);
        when(queue.findByDraft(draftId)).thenAnswer(i -> Optional.ofNullable(stored.get()));
        when(queue.enqueue(any())).thenAnswer(i -> { stored.set(i.getArgument(0)); return true; });
        when(queue.claim(now)).thenAnswer(i -> Optional.ofNullable(stored.get()));
        when(media.read(eq(draft),anyLong(),anyInt())).thenReturn(new byte[1024]);
    }
    private Job start() { return service.start(user,draftId,account,new YouTubeGatewayPort.Settings("Title","Description","public",false,false,true)); }
    private Job stage(String state,String session,String video) {
        Job j=start(); j=new Job(j.id(),j.draftId(),j.campaignId(),j.userId(),j.kocId(),j.accountId(),j.postId(),j.settings(),j.size(),
                j.fingerprint(),state,session,0,video,0,now,null,UUID.randomUUID(),now,now); stored.set(j); return j;
    }
    @Test void startOnlyEnqueuesAndRepeatedClickReturnsSameJob() {
        var first=start(); assertThat(start().id()).isEqualTo(first.id());
        verify(queue,times(1)).enqueue(any()); verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void unapprovedDraftCannotCreatePostOrQueueUpload() {
        when(draft.getStatus()).thenReturn(DraftStatus.SUBMITTED);
        assertThatThrownBy(this::start).isInstanceOf(com.influencer.content.core.domain.exception.ConflictException.class);
        verifyNoInteractions(google,posts,queue);
    }
    @Test void rejectedPermissionCannotReserveAPost() {
        doThrow(new YouTubeGatewayPort.Failure("KYC_REQUIRED",null)).when(google).check(koc,account);
        assertThatThrownBy(this::start).isInstanceOf(YouTubeGatewayPort.Failure.class);
        verifyNoInteractions(posts); verify(queue,never()).enqueue(any());
    }
    @Test void quotaExhaustionWaitsUntilPacificResetWithoutSendingBytes() {
        var j=stage("QUEUED",null,null);
        when(google.initiate(any(),any(),any(),anyLong())).thenThrow(new YouTubeGatewayPort.Failure("QUOTA_UPLOAD",null));
        service.runOne();
        verify(queue).progress(eq(j),eq("WAITING_QUOTA"),isNull(),eq(0L),isNull(),eq(0),
                eq(Instant.parse("2026-12-03T08:00:05Z")),eq("QUOTA_UPLOAD"),eq(now));
        verifyNoInteractions(media);
    }
    @Test void pendingComplianceCannotInitiateOrTransferToGoogle() {
        var j=stage("QUEUED",null,null);
        when(post.getStatus()).thenReturn(PostStatus.PENDING_CHECK);
        service.runOne();
        verify(queue).progress(eq(j),eq("QUEUED"),isNull(),eq(0L),isNull(),eq(0),eq(now.plusSeconds(15)),eq("COMPLIANCE_PENDING"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
        verifyNoInteractions(media);
    }
    @Test void failedComplianceCannotPublishAnOtherwiseApprovedDraft() {
        var j=stage("QUEUED",null,null);
        when(post.getStatus()).thenReturn(PostStatus.INVALID);
        service.runOne();
        verify(queue).progress(eq(j),eq("FAILED"),isNull(),eq(0L),isNull(),eq(0),eq(now),eq("COMPLIANCE_FAILED"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
        verifyNoInteractions(media);
    }
    @Test void retriesTheSameComplianceFailedJobAfterRecheck() {
        var j = stageComplianceFailure(null);
        when(post.getStatus()).thenReturn(PostStatus.INVALID);
        var rechecked = mock(PublishedPost.class);
        when(rechecked.getStatus()).thenReturn(PostStatus.VERIFIED);
        when(posts.republish(eq(user), eq(postId), any())).thenReturn(rechecked);
        when(queue.retry(j.id(), koc, now)).thenReturn(true);

        assertThat(service.retry(user, draftId).id()).isEqualTo(j.id());
        verify(queue).retry(j.id(), koc, now);
        verify(google, never()).initiate(any(), any(), any(), anyLong());
    }

    @Test void recheckThatStillFailsCannotQueueTheJob() {
        stageComplianceFailure(null);
        when(post.getStatus()).thenReturn(PostStatus.INVALID);
        when(posts.republish(eq(user), eq(postId), any())).thenReturn(post);

        assertThatThrownBy(() -> service.retry(user, draftId))
                .isInstanceOf(com.influencer.content.core.domain.exception.ConflictException.class);
        verify(queue, never()).retry(any(), any(), any());
    }

    @Test void complianceFailureWithExistingUploadSessionCannotRestart() {
        stageComplianceFailure("existing-session");
        assertThatThrownBy(() -> service.retry(user, draftId))
                .isInstanceOf(com.influencer.content.core.domain.exception.ConflictException.class);
        verifyNoInteractions(posts);
        verify(queue, never()).retry(any(), any(), any());
    }

    private Job stageComplianceFailure(String session) {
        var j = stage("FAILED", session, null);
        var failed = new Job(j.id(), j.draftId(), j.campaignId(), j.userId(), j.kocId(), j.accountId(),
                j.postId(), j.settings(), j.size(), j.fingerprint(), j.status(), session, 0, null, 0,
                now, "COMPLIANCE_FAILED", null, now, now);
        stored.set(failed);
        return failed;
    }

    @Test void persistSessionBeforeAnyBinaryTransfer() {
        var j=stage("QUEUED",null,null);
        when(google.initiate(any(),any(),any(),anyLong())).thenReturn("sensitive-session");
        service.runOne();
        verify(queue).progress(eq(j),eq("UPLOADING"),eq("sensitive-session"),eq(0L),isNull(),eq(0),eq(now),isNull(),eq(now));
        verifyNoInteractions(media); verify(google,never()).upload(any(),any(),any(),anyLong(),anyLong(),any());
    }
    @Test void lostFinalResponseRecoversVideoIdByProbeWithoutAnotherUpload() {
        var j=stage("RETRYING","sensitive-session",null);
        when(google.probe(koc,account,"sensitive-session",1024)).thenReturn(new YouTubeGatewayPort.Progress(1024,"abcdefghijk"));
        service.runOne();
        verify(queue).progress(eq(j),eq("PROCESSING"),eq("sensitive-session"),eq(1024L),eq("abcdefghijk"),eq(0),eq(now),isNull(),eq(now));
        verifyNoInteractions(media); verify(google,never()).initiate(any(),any(),any(),anyLong());
        verify(google,never()).upload(any(),any(),any(),anyLong(),anyLong(),any());
    }
    @Test void networkFailureKeepsSessionForSafeRetry() {
        var j=stage("UPLOADING","sensitive-session",null);
        when(google.probe(koc,account,"sensitive-session",1024)).thenReturn(new YouTubeGatewayPort.Progress(0,null));
        when(google.upload(any(),any(),any(),anyLong(),anyLong(),any())).thenThrow(new YouTubeGatewayPort.Failure("UPSTREAM_TEMPORARY",null));
        service.runOne();
        verify(queue).progress(eq(j),eq("RETRYING"),eq("sensitive-session"),eq(0L),isNull(),eq(1),any(),eq("UPSTREAM_TEMPORARY"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void expiredSessionNeverAutomaticallyCreatesAnotherVideo() {
        var j=stage("UPLOADING","expired-session",null);
        when(google.probe(any(),any(),any(),anyLong())).thenThrow(new YouTubeGatewayPort.Failure("SESSION_EXPIRED",null));
        service.runOne();
        verify(queue).progress(eq(j),eq("UNCERTAIN"),eq("expired-session"),eq(0L),isNull(),eq(0),eq(now),eq("SESSION_EXPIRED"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void privateVideoCannotCompleteCampaignPost() {
        stage("PROCESSING","session","abcdefghijk");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","private"));
        service.runOne(); verify(posts,never()).confirmPublishFromJob(any(),any(),any());
        verify(queue).progress(any(),eq("UPLOADED_PRIVATE"),any(),anyLong(),eq("abcdefghijk"),anyInt(),any(),isNull(),any());
    }
    @Test void publicProcessedVideoIsMappedToTheReservedCampaignPost() {
        stage("PROCESSING","session","abcdefghijk");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        service.runOne();
        verify(posts).confirmPublishFromJob(user,postId,new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/watch?v=abcdefghijk"));
        verify(queue).progress(any(),eq("PUBLISHED"),isNull(),eq(1024L),eq("abcdefghijk"),eq(0),eq(now),isNull(),eq(now));
    }
    @Test void anUploadedVideoCanFinalizeWithoutReadingExpiredDraftMediaOrUploadingAgain() {
        var j=stage("PROCESSING","session","abcdefghijk");
        clearInvocations(drafts);
        when(drafts.preview(draft)).thenThrow(new IllegalStateException("Media has expired"));
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        service.runOne();
        verify(posts).confirmPublishFromJob(user,postId,new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/watch?v=abcdefghijk"));
        verify(queue).progress(eq(j),eq("PUBLISHED"),isNull(),eq(1024L),eq("abcdefghijk"),eq(0),eq(now),isNull(),eq(now));
        verify(drafts,never()).preview(any());
        verifyNoInteractions(media);
        verify(google,never()).initiate(any(),any(),any(),anyLong());
        verify(google,never()).probe(any(),any(),any(),anyLong());
        verify(google,never()).upload(any(),any(),any(),anyLong(),anyLong(),any());
    }
    @Test void anAlreadyConfirmedMatchingPostReconcilesTheJobWithoutConfirmingOrUploadingAgain() {
        var j=stage("PROCESSING","session","abcdefghijk");
        when(post.getPostUrl()).thenReturn("https://www.youtube.com/watch?v=abcdefghijk");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","unlisted"));
        service.runOne();
        verify(posts,never()).confirmPublishFromJob(any(),any(),any());
        verify(queue).progress(eq(j),eq("PUBLISHED"),isNull(),eq(1024L),eq("abcdefghijk"),eq(0),eq(now),isNull(),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
        verifyNoInteractions(media);
    }
    @Test void aDifferentConfirmedUrlRequiresReviewWithoutOverwritingOrRestartingTheUpload() {
        var j=stage("PROCESSING","session","abcdefghijk");
        when(post.getPostUrl()).thenReturn("https://www.youtube.com/watch?v=other123456");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        service.runOne();
        verify(queue).progress(eq(j),eq("ACTION_REQUIRED"),eq("session"),eq(0L),eq("abcdefghijk"),eq(0),eq(now),eq("FINALIZATION_CONFLICT"),eq(now));
        verify(posts,never()).confirmPublishFromJob(any(),any(),any());
        verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void aRepeatedFinalizationConflictStopsInsteadOfReenteringLegacyFailureRecovery() {
        var j=stage("PROCESSING","session","abcdefghijk");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        when(posts.confirmPublishFromJob(any(),any(),any())).thenThrow(new com.influencer.content.core.domain.exception.ConflictException("Still blocked"));
        service.runOne();
        verify(queue).progress(eq(j),eq("ACTION_REQUIRED"),eq("session"),eq(0L),eq("abcdefghijk"),eq(0),eq(now),eq("FINALIZATION_CONFLICT"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void revokedAuthorizationDuringFinalizationStillRequiresReauthorization() {
        var j=stage("PROCESSING","session","abcdefghijk");
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        when(posts.confirmPublishFromJob(any(),any(),any())).thenThrow(new com.influencer.content.core.domain.exception.SocialAccountActionRequiredException("YouTube","REAUTH_REQUIRED"));
        service.runOne();
        verify(queue).progress(eq(j),eq("NEEDS_REAUTH"),eq("session"),eq(0L),eq("abcdefghijk"),eq(0),eq(now),eq("REAUTH_REQUIRED"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
    }
    @Test void aTransientStatusFailureRetriesOnlyFinalizationAndHasABoundedRetryCount() {
        var j=stage("PROCESSING","session","abcdefghijk");
        j=new Job(j.id(),j.draftId(),j.campaignId(),j.userId(),j.kocId(),j.accountId(),j.postId(),j.settings(),j.size(),j.fingerprint(),
                j.status(),j.sessionUrl(),j.offset(),j.videoId(),7,j.nextAttemptAt(),j.error(),j.lease(),j.createdAt(),j.updatedAt());
        stored.set(j);
        when(google.status(koc,account,"abcdefghijk")).thenThrow(new YouTubeGatewayPort.Failure("UPSTREAM_TEMPORARY",null));
        service.runOne();
        verify(queue).progress(eq(j),eq("ACTION_REQUIRED"),eq("session"),eq(0L),eq("abcdefghijk"),eq(8),any(),eq("UPSTREAM_TEMPORARY"),eq(now));
        verify(google,never()).initiate(any(),any(),any(),anyLong());
        verify(google,never()).upload(any(),any(),any(),anyLong(),anyLong(),any());
    }
    @Test void resetUsesCalendarMidnightAcrossDaylightSavingTransitions() {
        assertThat(YouTubePublishingService.nextReset(Instant.parse("2026-07-01T10:00:00Z"))).isEqualTo(Instant.parse("2026-07-02T07:00:00Z"));
        assertThat(YouTubePublishingService.nextReset(Instant.parse("2026-12-03T05:00:00Z"))).isEqualTo(Instant.parse("2026-12-03T08:00:00Z"));
        assertThat(YouTubePublishingService.nextReset(Instant.parse("2026-03-08T08:01:00Z"))).isEqualTo(Instant.parse("2026-03-09T07:00:00Z"));
    }

    @Test void stoppedOrCompletedCampaignCannotStartOrRetryYouTubePublishing() {
        for (String status : java.util.List.of("CANCELLED", "COMPLETED")) {
            campaignStatus[0] = status;
            assertThatThrownBy(this::start)
                    .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        }
        verifyNoInteractions(google, posts);
        verify(queue, never()).enqueue(any());

        campaignStatus[0] = "ACTIVE";
        var j = stageComplianceFailure(null);
        clearInvocations(queue, google, posts);
        campaignStatus[0] = "CANCELLED";
        assertThatThrownBy(() -> service.retry(user, draftId))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        verify(queue, never()).retry(any(), any(), any());
        verifyNoInteractions(google, posts);
    }
    @Test void jobAlreadyUploadedStillRecordsTheLinkAfterCampaignStops() {
        stage("PROCESSING","session","abcdefghijk");
        campaignStatus[0] = "CANCELLED";   // video đã nằm trên YouTube: job hoàn tất, không kiểm campaign
        jobStatus = "CANCELLED";
        when(google.status(koc,account,"abcdefghijk")).thenReturn(new YouTubeGatewayPort.Video("abcdefghijk","READY","public"));
        service.runOne();
        verify(posts).confirmPublishFromJob(user,postId,new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/watch?v=abcdefghijk"));
        verify(posts, never()).confirmPublish(any(), any(), any());
        assertThat(jobStatusCalls).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"QUEUED,,CANCELLED", "QUEUED,,COMPLETED",
            "RETRYING,,completed", "WAITING_QUOTA,,CANCELLED"})
    void jobChuaTaiLen_campaignDong_huyKhongThuLai(String state, String session, String status) {
        var j = stage(state, session, null);
        clearInvocations(google, media, posts);
        jobStatus = status;
        assertThat(service.runOne()).isTrue();
        verify(queue).progress(eq(j), eq("FAILED"), eq(session), eq(0L), isNull(), eq(0), eq(now),
                eq(YouTubePublishingService.CAMPAIGN_CLOSED), eq(now));
        verifyNoInteractions(google, media);
        verify(posts, never()).confirmPublishFromJob(any(), any(), any());
    }

    @Test void phienTaiDo_campaignDong_probeChuaCoVideo_huyKhongGuiThemByte() {
        var j = stage("UPLOADING", "half-session", null);
        clearInvocations(google, media, posts);
        jobStatus = "CANCELLED";
        when(google.probe(koc, account, "half-session", 1024)).thenReturn(new YouTubeGatewayPort.Progress(512, null));
        service.runOne();
        verify(queue).progress(eq(j), eq("FAILED"), eq("half-session"), eq(0L), isNull(), eq(0), eq(now),
                eq(YouTubePublishingService.CAMPAIGN_CLOSED), eq(now));
        verify(google, never()).upload(any(), any(), any(), anyLong(), anyLong(), any());
        verifyNoInteractions(media);
    }

    @Test void phienTaiDo_campaignDong_probeThayVideoDaXong_giuVideoDeXacNhan() {
        var j = stage("UPLOADING", "half-session", null);
        clearInvocations(google, media, posts);
        jobStatus = "CANCELLED";
        when(google.probe(koc, account, "half-session", 1024)).thenReturn(new YouTubeGatewayPort.Progress(1024, "abcdefghijk"));
        service.runOne();
        verify(queue).progress(eq(j), eq("PROCESSING"), eq("half-session"), eq(1024L), eq("abcdefghijk"), eq(0), eq(now),
                isNull(), eq(now));
        verify(google, never()).upload(any(), any(), any(), anyLong(), anyLong(), any());
        verifyNoInteractions(media);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"UPSTREAM_TEMPORARY", "RATE_LIMIT", "QUOTA_UPLOAD"})
    void phienTaiDo_campaignDong_probeLoiTam_henLaiKhongGuiByte(String code) {
        var j = stage("UPLOADING", "half-session", null);
        clearInvocations(google, media, posts);
        jobStatus = "COMPLETED";
        when(google.probe(any(), any(), any(), anyLong())).thenThrow(new YouTubeGatewayPort.Failure(code, null));
        service.runOne();
        verify(queue).progress(eq(j), eq("RETRYING"), eq("half-session"), eq(0L), isNull(), eq(1), any(),
                eq(YouTubePublishingService.CAMPAIGN_CLOSED_PROBE_FAILED), eq(now));
        verify(google, never()).upload(any(), any(), any(), anyLong(), anyLong(), any());
        verifyNoInteractions(media);
    }

    @Test void phienTaiDo_campaignDong_phienHetHan_huy() {
        var j = stage("UPLOADING", "half-session", null);
        clearInvocations(google, media, posts);
        jobStatus = "CANCELLED";
        when(google.probe(any(), any(), any(), anyLong())).thenThrow(new YouTubeGatewayPort.Failure("SESSION_EXPIRED", null));
        service.runOne();
        verify(queue).progress(eq(j), eq("FAILED"), eq("half-session"), eq(0L), isNull(), eq(0), eq(now),
                eq(YouTubePublishingService.CAMPAIGN_CLOSED), eq(now));
        verifyNoInteractions(media);
    }

    @Test void khongDocDuocTrangThaiCampaign_giuJobHenLai_khongTaiLen_khongTangFailures() {
        var j = stage("UPLOADING", "half-session", null);
        clearInvocations(google, media, posts);
        j = new Job(j.id(), j.draftId(), j.campaignId(), j.userId(), j.kocId(), j.accountId(), j.postId(), j.settings(),
                j.size(), j.fingerprint(), "UPLOADING", "half-session", 512, null, 7, now, null, j.lease(), now, now);
        stored.set(j);
        jobStatusError = new com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException("down", null);
        service.runOne();
        verify(queue).progress(eq(j), eq("UPLOADING"), eq("half-session"), eq(512L), isNull(), eq(7),
                eq(now.plusSeconds(60)), eq(YouTubePublishingService.CAMPAIGN_STATUS_UNAVAILABLE), eq(now));
        verifyNoInteractions(google, media);

        // Lỗi bất kỳ khác (RuntimeException) cũng giữ job, không chuyển ACTION_REQUIRED
        clearInvocations(queue);
        jobStatusError = new IllegalStateException("boom");
        service.runOne();
        verify(queue).progress(eq(j), eq("UPLOADING"), eq("half-session"), eq(512L), isNull(), eq(7),
                eq(now.plusSeconds(60)), eq(YouTubePublishingService.CAMPAIGN_STATUS_UNAVAILABLE), eq(now));
        verifyNoInteractions(google, media);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"ACTIVE", "READY_TO_RECRUIT"})
    void campaignConMo_jobChayBinhThuong(String status) {
        var j = stage("QUEUED", null, null);
        clearInvocations(google, media, posts);
        jobStatus = status;
        when(google.initiate(any(), any(), any(), anyLong())).thenReturn("sensitive-session");
        service.runOne();
        verify(queue).progress(eq(j), eq("UPLOADING"), eq("sensitive-session"), eq(0L), isNull(), eq(0), eq(now), isNull(), eq(now));
        assertThat(jobStatusCalls).isEqualTo(1);
    }

    @Test void jobDaHuyViCampaignDong_khongChoThuLai() {
        // queue.retry chỉ nhận NEEDS_REAUTH/ACTION_REQUIRED/UPLOADED_PRIVATE/FAILED-COMPLIANCE_FAILED;
        // thêm nữa campaign đóng thì retry bị guard chặn trước khi gọi queue.
        var j = stage("FAILED", null, null);
        stored.set(new Job(j.id(), j.draftId(), j.campaignId(), j.userId(), j.kocId(), j.accountId(), j.postId(),
                j.settings(), j.size(), j.fingerprint(), "FAILED", null, 0, null, 0, now,
                YouTubePublishingService.CAMPAIGN_CLOSED, null, now, now));
        campaignStatus[0] = "CANCELLED";
        assertThatThrownBy(() -> service.retry(user, draftId))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        verify(queue, never()).retry(any(), any(), any());
    }
}
