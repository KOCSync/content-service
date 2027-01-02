package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.EventBusPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.application.port.out.PostPublishedEvent;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PlatformCapabilityPort;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.SampleShipment;
import com.influencer.content.core.domain.model.ShipmentStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A5 — publish gắn obligation vào post; confirmPublish chỉ hợp lệ khi
 * obligation OPEN + trước deadline, đồng thời đếm bài đạt (BR-4.x + A5).
 */
class PostServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID BUSINESS_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    private final FakeDraftRepo drafts = new FakeDraftRepo();
    private final FakePostRepo posts = new FakePostRepo();
    private final FakeCheckRepo checks = new FakeCheckRepo();
    private final FakeObligationRepo obligations = new FakeObligationRepo();
    private final FakeKocResolve kocResolve = new FakeKocResolve(USER_ID, KOC_ID);
    private final FakeEventBus eventBus = new FakeEventBus();
    private final FakeTikTokVideos tikTokVideos = new FakeTikTokVideos();
    private final FakeShipmentRepo shipments = new FakeShipmentRepo();
    private final FakeAgreementPort agreements = new FakeAgreementPort();
    private final FakeAuditLog auditLog = new FakeAuditLog();
    private final FakePerformanceRepo performance = new FakePerformanceRepo();
    private final FakeKocReputation reputation = new FakeKocReputation();

    private ManagePostUseCase service() {
        return new PostService(drafts, posts, checks, kocResolve, eventBus, obligations,
                java.util.Map.of(com.influencer.content.core.domain.model.PlatformType.TIKTOK,
                        tikTokVideos),
                shipments, agreements, performance, reputation, auditLog,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));
    }

    private ManagePostUseCase service(PlatformCapabilityPort capabilities) {
        return service(capabilities, java.time.Duration.ofDays(7));
    }

    private ManagePostUseCase service(PlatformCapabilityPort capabilities,
                                      java.time.Duration anomalyMinimumPostAge) {
        return new PostService(drafts, posts, checks, kocResolve, eventBus, obligations,
                java.util.Map.of(PlatformType.TIKTOK, tikTokVideos), shipments, agreements,
                performance, reputation, auditLog,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), capabilities,
                anomalyMinimumPostAge);
    }

    /** Trạng thái campaign-service trả về; null = campaign-service lỗi / timeout. */
    private String campaignStatus = "ACTIVE";
    private final List<UUID> statusChecks = new ArrayList<>();

    private ManagePostUseCase guardedService() {
        return new PostService(drafts, posts, checks, kocResolve, eventBus, obligations,
                Map.of(PlatformType.TIKTOK, tikTokVideos), shipments, agreements, performance, reputation, auditLog,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), catalog(PlatformType.TIKTOK, true, true),
                Duration.ofDays(7),
                com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort.NO_OP,
                com.influencer.content.core.application.port.out.BatchTransactionPort.NO_OP, Duration.ofDays(30),
                com.influencer.content.core.application.port.out.PostCaptionPort.NO_OP,
                ComplianceFlagResolutionRepositoryPort.NO_OP,
                new CampaignOpenGuard(campaignId -> {
                    statusChecks.add(campaignId);
                    if (campaignStatus == null) {
                        throw new com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException(
                                "Chưa kiểm tra được trạng thái chiến dịch", null);
                    }
                    return campaignStatus;
                }));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CANCELLED", "COMPLETED"})
    void campaignDaDung_chanDangBaiDangLaiVaGuiLink422(String status) {
        ContentDraft approved = givenApprovedDraft();
        PublishedPost verified = givenVerifiedPost(givenObligation(1, 7));
        PublishedPost invalid = PublishedPost.create(givenApprovedDraft(UUID.randomUUID()).getId(), CAMPAIGN_ID,
                BUSINESS_ID, KOC_ID, PlatformType.TIKTOK, null, NOW);
        invalid.markChecked(PostStatus.INVALID);
        posts.save(invalid);
        int postsBefore = posts.rows.size();
        campaignStatus = status;

        assertThatThrownBy(() -> guardedService().publish(USER_ID,
                new ManagePostUseCase.PublishCommand(approved.getId(), PlatformType.TIKTOK)))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class)
                .hasMessage("Chiến dịch đã dừng/kết thúc");
        assertThatThrownBy(() -> guardedService().republish(USER_ID, invalid.getId(),
                new ManagePostUseCase.RepublishCommand()))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);
        assertThatThrownBy(() -> guardedService().confirmPublish(USER_ID, verified.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@koc/video/123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.CampaignClosedException.class);

        assertThat(posts.rows).hasSize(postsBefore);
        assertThat(posts.rows.get(verified.getId()).getPostUrl()).isNull();
        assertThat(posts.rows.get(invalid.getId()).getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(eventBus.events).isEmpty();
        assertThat(statusChecks).containsOnly(CAMPAIGN_ID).hasSize(3);
    }

    @Test
    void campaignDangChay_dangBaiVaGuiLinkQua() {
        ContentDraft approved = givenApprovedDraft();
        PublishedPost verified = givenVerifiedPost(givenObligation(2, 7));

        assertThat(guardedService().publish(USER_ID,
                new ManagePostUseCase.PublishCommand(approved.getId(), PlatformType.TIKTOK))).isNotNull();
        guardedService().confirmPublish(USER_ID, verified.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@koc/video/123"));

        assertThat(posts.rows.get(verified.getId()).getPostUrl()).contains("tiktok.com");
        assertThat(statusChecks).hasSize(2);
    }

    @Test
    void campaignServiceLoi_khongChoGuiLink503() {
        PublishedPost verified = givenVerifiedPost(givenObligation(1, 7));
        campaignStatus = null;

        assertThatThrownBy(() -> guardedService().confirmPublish(USER_ID, verified.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@koc/video/123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException.class);
        assertThat(posts.rows.get(verified.getId()).getPostUrl()).isNull();
    }

    @Test
    void confirmPublish_postCuaKocKhac_404TruocKhiGoiCampaignService() {
        PublishedPost other = PublishedPost.create(givenApprovedDraft().getId(), CAMPAIGN_ID, BUSINESS_ID,
                UUID.randomUUID(), PlatformType.TIKTOK, null, NOW);
        other.markChecked(PostStatus.VERIFIED);
        posts.save(other);
        campaignStatus = "CANCELLED";

        assertThatThrownBy(() -> guardedService().confirmPublish(USER_ID, other.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@koc/video/123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.PostNotFoundException.class);
        assertThat(statusChecks).isEmpty();
    }

    @Test
    void confirmPublishFromJob_khongKiemTrangThaiCampaign() {
        PublishedPost verified = givenVerifiedPost(givenObligation(1, 7));
        campaignStatus = "CANCELLED";

        guardedService().confirmPublishFromJob(USER_ID, verified.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@koc/video/123"));

        assertThat(posts.rows.get(verified.getId()).getPostUrl()).contains("tiktok.com");
        assertThat(statusChecks).isEmpty();
    }

    private static PlatformCapabilityPort catalog(PlatformType code, boolean enabled, boolean supported) {
        return () -> Map.of(code, new PlatformCapabilityPort.Capability(
                code, code.name(), enabled, supported));
    }

    private ManagePostUseCase youtubeService(PlatformVideoQueryPort youtube) {
        return new PostService(drafts, posts, checks, kocResolve, eventBus, obligations,
                Map.of(PlatformType.YOUTUBE, youtube), shipments, agreements, performance, reputation, auditLog,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), catalog(PlatformType.YOUTUBE, true, true), Duration.ofDays(7));
    }

    private PublishedPost givenVerifiedYouTubePost() {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID, PlatformType.YOUTUBE, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        return posts.save(post);
    }

    @Test
    void confirmsYouTubeShortsWithVerificationEnabledAndStoresCanonicalVideoId() {
        var youtube = org.mockito.Mockito.mock(PlatformVideoQueryPort.class);
        org.mockito.Mockito.when(youtube.fetchVideoInfo(KOC_ID, "Abc_def-123"))
                .thenReturn(new PlatformVideoQueryPort.VideoInfo(true, true, "Owned short", "", List.of(), 10, 2, 1, null));
        PublishedPost post = givenVerifiedYouTubePost();
        var service = youtubeService(youtube);
        service.confirmPublish(USER_ID, post.getId(), new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/shorts/Abc_def-123?si=fixture"));
        assertThat(post.getPostUrl()).isEqualTo("https://www.youtube.com/watch?v=Abc_def-123");
        assertThat(post.getExternalPostId()).isEqualTo("Abc_def-123");
        org.mockito.Mockito.verify(youtube).fetchVideoInfo(KOC_ID, "Abc_def-123");

        PublishedPost another = givenVerifiedYouTubePost();
        assertThatThrownBy(() -> service.confirmPublish(USER_ID, another.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://youtu.be/Abc_def-123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.OwnershipVerificationException.class)
                .hasMessageContaining("URL");
        assertThat(another.getPostUrl()).isNull();
        org.mockito.Mockito.verify(youtube, org.mockito.Mockito.times(1)).fetchVideoInfo(KOC_ID, "Abc_def-123");
    }

    @Test
    void aParsedYouTubeLinkStillRequiresTheVideoToBelongToTheLinkedChannel() {
        var youtube = org.mockito.Mockito.mock(PlatformVideoQueryPort.class);
        org.mockito.Mockito.when(youtube.fetchVideoInfo(KOC_ID, "Abc_def-123"))
                .thenReturn(new PlatformVideoQueryPort.VideoInfo(true, false, null, null, List.of(), null, null, null, null));
        PublishedPost post = givenVerifiedYouTubePost();
        assertThatThrownBy(() -> youtubeService(youtube).confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/shorts/Abc_def-123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.OwnershipVerificationException.class);
        assertThat(post.getPostUrl()).isNull();
    }

    private ContentDraft givenApprovedDraft() {
        return givenApprovedDraft(null);
    }

    private ContentDraft givenApprovedDraft(UUID taskId) {
        ContentDraft draft = ContentDraft.create(CAMPAIGN_ID, taskId, BUSINESS_ID, KOC_ID,
                1, "https://cdn.example.com/draft.mp4", NOW);
        draft.applyDecision(com.influencer.content.core.domain.model.FeedbackDecision.APPROVED);
        drafts.save(draft);
        return draft;
    }

    private ContentDraft givenDraft(DraftStatus status) {
        ContentDraft draft = ContentDraft.create(CAMPAIGN_ID, null, BUSINESS_ID, KOC_ID,
                1, "https://cdn.example.com/draft.mp4", NOW);
        if (status == DraftStatus.APPROVED) {
            draft.applyDecision(com.influencer.content.core.domain.model.FeedbackDecision.APPROVED);
        }
        drafts.save(draft);
        return draft;
    }

    private PublishingObligation givenObligation(int requiredPosts, int durationDays) {
        PublishingObligation obligation = PublishingObligation.create(
                UUID.randomUUID(), CAMPAIGN_ID, KOC_ID, requiredPosts, durationDays, NOW);
        obligations.save(obligation);
        return obligation;
    }

    private PublishedPost givenVerifiedPost(PublishingObligation obligation) {
        return givenVerifiedPost(obligation, null);
    }

    private PublishedPost givenVerifiedPost(PublishingObligation obligation, UUID taskId) {
        ContentDraft draft = givenApprovedDraft(taskId);
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, obligation.getId(), NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.save(post);
        return post;
    }

    private PublishedPost givenConfirmedPost(String postUrl) {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        post.confirmPublish(postUrl, NOW);
        posts.save(post);
        return post;
    }

    @Test
    void sameApprovedDraftCanHaveOnePostPerPlatform() {
        ContentDraft draft=givenApprovedDraft();
        PlatformCapabilityPort enabled=()->Map.of(
                PlatformType.TIKTOK,new PlatformCapabilityPort.Capability(PlatformType.TIKTOK,"TikTok",true,true),
                PlatformType.YOUTUBE,new PlatformCapabilityPort.Capability(PlatformType.YOUTUBE,"YouTube",true,true));
        var useCase=service(enabled);
        var tikTok=useCase.publish(USER_ID,new ManagePostUseCase.PublishCommand(draft.getId(),PlatformType.TIKTOK));
        var youtube=useCase.publish(USER_ID,new ManagePostUseCase.PublishCommand(draft.getId(),PlatformType.YOUTUBE));
        assertThat(tikTok.getId()).isNotEqualTo(youtube.getId());
        assertThat(posts.rows).hasSize(2);
        assertThatThrownBy(()->useCase.publish(USER_ID,new ManagePostUseCase.PublishCommand(draft.getId(),PlatformType.YOUTUBE)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(()->useCase.publish(USER_ID,new ManagePostUseCase.PublishCommand(draft.getId(),PlatformType.TIKTOK)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void publish_ganObligationTheoCampaignKoc() {
        ContentDraft draft = givenApprovedDraft();
        givenObligation(2, 7);

        PublishedPost post = service().publish(USER_ID,
                new ManagePostUseCase.PublishCommand(draft.getId(), PlatformType.TIKTOK));

        assertThat(post.getObligationId()).isNotNull();
        assertThat(obligations.saved).hasSize(1);
        assertThat(post.getObligationId()).isEqualTo(obligations.saved.get(0).getId());
    }

    @Test
    void publish_platformDisabled_khongGhiPost() {
        ContentDraft draft = givenApprovedDraft();
        assertThatThrownBy(() -> service(catalog(PlatformType.TIKTOK, false, true)).publish(USER_ID,
                new ManagePostUseCase.PublishCommand(draft.getId(), PlatformType.TIKTOK)))
                .isInstanceOf(OperationNotPermittedException.class);
        assertThat(posts.rows).isEmpty();
    }

    @Test
    void confirm_unsupportedPlatform_luuUrlNhungKhongExternalId() {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.FACEBOOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.save(post);

        ManagePostUseCase.ConfirmPublishResult result = service(
                catalog(PlatformType.FACEBOOK, true, false)).confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.facebook.com/example/posts/123"));

        assertThat(result.post().getPostUrl()).isEqualTo("https://www.facebook.com/example/posts/123");
        assertThat(result.post().getExternalPostId()).isNull();
        assertThat(auditLog.logs).anyMatch(log -> log.getEventType()
                == com.influencer.content.core.domain.model.ContentAuditEventType.POST_VERIFICATION_SKIPPED);
    }

    @Test
    void dailyBaseline_loaiBaiDangDuocDanhGia() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@creator/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "title", null, List.of(),
                        1000, 100, 20, 10));

        int saved = service(catalog(PlatformType.TIKTOK, true, true),
                java.time.Duration.ZERO).collectDailyPerformance(10);

        assertThat(saved).isEqualTo(1);
        assertThat(performance.lastBaselineKocId).isEqualTo(KOC_ID);
        assertThat(performance.lastBaselinePlatform).isEqualTo(PlatformType.TIKTOK);
        assertThat(performance.lastExcludedPostId).isEqualTo(post.getId());
        assertThat(performance.lastPublishedBefore).isEqualTo(NOW);
    }

    @Test
    void dailySnapshot_baiChuaDuBayNgay_vanLuuNhungKhongDanhGiaAnomaly() {
        givenConfirmedPost("https://www.tiktok.com/@creator/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "title", null, List.of(),
                        1000, 100, 20, 10));

        int saved = service().collectDailyPerformance(10);

        assertThat(saved).isEqualTo(1);
        assertThat(performance.lastBaselineKocId).isNull();
        assertThat(performance.saved.get(0).getAnomalyStatus())
                .isEqualTo(com.influencer.content.core.domain.model.PostPerformanceSnapshot.AnomalyStatus.NORMAL);
    }

    @Test
    void publish_khongCoObligation_obligationIdNull_vanChay() {
        ContentDraft draft = givenApprovedDraft();

        PublishedPost post = service().publish(USER_ID,
                new ManagePostUseCase.PublishCommand(draft.getId(), PlatformType.TIKTOK));

        assertThat(post.getObligationId()).isNull();
    }

    @Test
    void publish_draftChuaApproved_blok() {
        ContentDraft draft = givenDraft(DraftStatus.SUBMITTED);
        givenObligation(1, 7);

        assertThatThrownBy(() -> service().publish(USER_ID,
                new ManagePostUseCase.PublishCommand(draft.getId(), PlatformType.TIKTOK)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("APPROVED");
    }

    @Test
    void confirmPublish_hopLe_tangCountLenObligation() {
        PublishingObligation obligation = givenObligation(2, 7);
        PublishedPost post = givenVerifiedPost(obligation);

        service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);
        assertThat(posts.rows.get(post.getId()).getPostUrl()).contains("tiktok.com");
    }

    @Test
    void confirmPublish_datSoBai_obligationFulfilled() {
        PublishingObligation obligation = givenObligation(1, 7);
        PublishedPost post = givenVerifiedPost(obligation);

        service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void confirmPublish_obligationDaBreached_blok() {
        PublishingObligation obligation = givenObligation(1, 7);
        obligation.markBreached(NOW.plus(Duration.ofDays(8)));
        PublishedPost post = givenVerifiedPost(obligation);

        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("OPEN");
        assertThat(obligation.getVerifiedPostCount()).isZero();
    }

    @Test
    void confirmPublish_obligationDaFulfilled_blok() {
        PublishingObligation obligation = givenObligation(1, 7);
        obligation.confirmPost(NOW.plus(Duration.ofHours(1)));
        PublishedPost post = givenVerifiedPost(obligation);

        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void confirmPublish_khongCoObligation_vanChay() {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.save(post);

        service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(post.getPostUrl()).contains("tiktok.com");
        assertThat(drafts.findById(draft.getId()).orElseThrow().getVideoDeleteAfter())
                .isEqualTo(NOW.plus(Duration.ofDays(30)));
        assertThat(drafts.findById(draft.getId()).orElseThrow().getVideoRetentionReason())
                .isEqualTo(com.influencer.content.core.domain.model.VideoRetentionReason.POST_PUBLISHED);
    }

    @Test
    void confirmPublish_requiresReauthorizationWithoutWrappingAs503OrChangingThePost() {
        PublishingObligation obligation = givenObligation(1, 7);
        PublishedPost post = givenVerifiedPost(obligation);
        tikTokVideos.failure = new com.influencer.content.core.domain.exception.SocialAccountActionRequiredException("YouTube", "REAUTH_REQUIRED");
        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/123")))
                .isInstanceOf(com.influencer.content.core.domain.exception.SocialAccountActionRequiredException.class)
                .hasMessageContaining("YouTube");
        assertThat(post.getPostUrl()).isNull();
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(obligation.getVerifiedPostCount()).isZero();
    }

    @Test
    void crossPostingOneDraftDoesNotCountTheDeliverableTwiceOrBlockAFulfilledObligation() {
        for (int required : new int[]{1, 2}) {
            PublishingObligation obligation = givenObligation(required, 7);
            ContentDraft draft = givenApprovedDraft();
            PublishedPost first = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                    PlatformType.TIKTOK, obligation.getId(), NOW);
            first.markChecked(PostStatus.VERIFIED);
            first.confirmPublish("https://www.tiktok.com/@fixture/video/123", NOW);
            posts.save(first);
            obligation.confirmPost(NOW);
            PublishedPost second = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                    PlatformType.YOUTUBE, obligation.getId(), NOW);
            second.markChecked(PostStatus.VERIFIED);
            posts.save(second);

            service(catalog(PlatformType.YOUTUBE, true, false)).confirmPublish(USER_ID, second.getId(),
                    new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/watch?v=abcdefghij" + required));

            assertThat(second.getPostUrl()).contains("youtube.com");
            assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
            assertThat(obligation.getStatus()).isEqualTo(required == 1 ? ObligationStatus.FULFILLED : ObligationStatus.OPEN);
        }
    }

    @Test
    void confirmPublish_khongPhaiKocCuaMinh_throws() {
        PublishingObligation obligation = givenObligation(1, 7);
        PublishedPost post = givenVerifiedPost(obligation);
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/v/1")))
                .isInstanceOf(com.influencer.content.core.domain.exception.PostNotFoundException.class);
        assertThat(obligation.getVerifiedPostCount()).isZero();
    }

    // ===== SEC-1 — ngan truy cap cheo doanh nghiep =====

    @Test
    void list_businessChu_thayPost() {
        givenVerifiedPost(givenObligation(1, 7));

        assertThat(service().list(BUSINESS_ID, USER_ID, false, null)).hasSize(1);
    }

    @Test
    void list_businessKhac_khongThayPost() {
        givenVerifiedPost(givenObligation(1, 7));

        assertThat(service().list(UUID.randomUUID(), USER_ID, false, null)).isEmpty();
    }

    @Test
    void list_admin_khongLocThayTatCa() {
        givenVerifiedPost(givenObligation(1, 7));

        assertThat(service().list(null, USER_ID, false, null)).hasSize(1);
    }

    @Test
    void list_kocChu_thayPost() {
        givenVerifiedPost(givenObligation(1, 7));

        assertThat(service().list(null, USER_ID, true, null)).hasSize(1);
    }

    @Test
    void list_kocKhac_khongThayPost() {
        givenVerifiedPost(givenObligation(1, 7));
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThat(service().list(null, USER_ID, true, null)).isEmpty();
    }

    @Test
    void getById_businessKhac_tra404() {
        PublishedPost post = givenVerifiedPost(givenObligation(1, 7));

        assertThatThrownBy(() -> service().getById(UUID.randomUUID(), UUID.randomUUID(), false,
                post.getId()))
                .isInstanceOf(com.influencer.content.core.domain.exception.PostNotFoundException.class);
    }

    @Test
    void getById_kocKhac_tra404() {
        PublishedPost post = givenVerifiedPost(givenObligation(1, 7));
        kocResolve.mappedKocId = UUID.randomUUID();

        assertThatThrownBy(() -> service().getById(null, USER_ID, true, post.getId()))
                .isInstanceOf(com.influencer.content.core.domain.exception.PostNotFoundException.class);
    }

    @Test
    void getById_admin_khongLocTenant_pass() {
        PublishedPost post = givenVerifiedPost(givenObligation(1, 7));

        assertThat(service().getById(null, USER_ID, false, post.getId()).getId())
                .isEqualTo(post.getId());
    }

    // ===== BIZ-5 — tracking URL + final-verify chong gian lan =====

    @Test
    void confirmPublish_taoTrackingUrl_theoRefKocCampaign() {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.save(post);

        service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(posts.rows.get(post.getId()).getTrackingUrl())
                .isEqualTo("https://www.tiktok.com/@koc/video/123?ref=koc_" + KOC_ID + "_" + CAMPAIGN_ID);
    }

    @Test
    void confirmPublish_urlCoSanQuery_dungAmpersand() {
        ContentDraft draft = givenApprovedDraft();
        PublishedPost post = PublishedPost.create(draft.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        posts.save(post);

        service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123?is_from_webapp=1"));

        assertThat(posts.rows.get(post.getId()).getTrackingUrl())
                .contains("?ref=koc_");
    }

    @Test
    void confirmPublish_urlDaDuocPostKhac_claim_blok() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7777777777777777777");
        ContentDraft draft2 = givenApprovedDraft();
        PublishedPost post2 = PublishedPost.create(draft2.getId(), CAMPAIGN_ID, BUSINESS_ID, KOC_ID,
                PlatformType.TIKTOK, null, NOW);
        post2.markChecked(PostStatus.VERIFIED);
        posts.save(post2);

        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post2.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/7777777777777777777")))
                .isInstanceOf(com.influencer.content.core.domain.exception.OwnershipVerificationException.class);
        assertThat(posts.rows.get(post2.getId()).getPostUrl()).isNull();
    }

    @Test
    void confirmPublish_traProductUrlTuShipmentQuaObligation() {
        PublishingObligation obligation = givenObligation(2, 7);
        shipments.save(SampleShipment.restore(obligation.getShipmentId(), CAMPAIGN_ID,
                BUSINESS_ID, KOC_ID, "Son moi", "https://shop.tiktok.com/view/product/123",
                2, 7, null, ShipmentStatus.PENDING, NOW, null, null));
        PublishedPost post = givenVerifiedPost(obligation);

        var result = service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(result.productUrl()).isEqualTo("https://shop.tiktok.com/view/product/123");
        assertThat(result.post().getPostUrl()).contains("tiktok.com");
    }

    @Test
    void confirmPublish_khongCoShipment_productUrlNull() {
        PublishingObligation obligation = givenObligation(2, 7);
        PublishedPost post = givenVerifiedPost(obligation);

        var result = service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand(
                        "https://www.tiktok.com/@koc/video/123"));

        assertThat(result.productUrl()).isNull();
    }

    @Test
    void noSampleCampaignNeverQueriesShipmentWithNullIdAndRetryDoesNotDoubleCount() {
        PublishingObligation obligation = PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID, 1, 7, NOW);
        obligations.save(obligation);
        PublishedPost post = givenVerifiedPost(obligation);
        String url = "https://www.tiktok.com/@fixture/video/123";
        service().confirmPublish(USER_ID, post.getId(), new ManagePostUseCase.ConfirmPublishCommand(url));
        service().confirmPublish(USER_ID, post.getId(), new ManagePostUseCase.ConfirmPublishCommand(url + "?share=1"));
        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
        assertThat(post.getPostUrl()).isEqualTo(url);
    }

    @Test
    void noSampleLegacyHalfWriteCanConsumeItsOrphanCreditWithoutResetOrAnotherIncrement() {
        PublishingObligation obligation = PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID, 1, 7, NOW);
        obligation.confirmPost(NOW);
        obligations.save(obligation);
        PublishedPost post = givenVerifiedPost(obligation);
        service().confirmPublish(USER_ID, post.getId(), new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/123"));
        assertThat(post.getPostUrl()).isNotNull();
        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void aGenuinelyFulfilledNoSampleObligationDoesNotGainExtraCreditForAnotherDraft() {
        PublishingObligation obligation = PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID, 1, 7, NOW);
        obligations.save(obligation);
        PublishedPost first = givenVerifiedPost(obligation);
        service().confirmPublish(USER_ID, first.getId(), new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/123"));
        PublishedPost another = givenVerifiedPost(obligation);
        tikTokVideos.byVideoId.put("456", new PlatformVideoQueryPort.VideoInfo(true, true, "Owned fixture", "", List.of(), null, null, null, null));
        assertThatThrownBy(() -> service().confirmPublish(USER_ID, another.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/456")))
                .isInstanceOf(ConflictException.class);
        assertThat(another.getPostUrl()).isNull();
        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
    }

    @Test
    void distinctApprovedTasksKeepSeparatePostsAfterMinimumIsMet() {
        var obligation = PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID, 1, 7, NOW);
        obligations.save(obligation);
        UUID firstTask = UUID.randomUUID();
        var first = givenVerifiedPost(obligation, firstTask);
        var second = givenVerifiedPost(obligation, UUID.randomUUID());
        var sameTask = givenVerifiedPost(obligation, firstTask);
        var ownVideo = new PlatformVideoQueryPort.VideoInfo(true, true, "Owned", "", List.of(), null, null, null, null);
        tikTokVideos.byVideoId.put("456", ownVideo);
        tikTokVideos.byVideoId.put("789", ownVideo);
        service().confirmPublish(USER_ID, first.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/123"));
        service().confirmPublish(USER_ID, second.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/456"));
        assertThatThrownBy(() -> service().confirmPublish(USER_ID, sameTask.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/789")))
                .isInstanceOf(ConflictException.class);
        assertThat(first.getPostUrl()).endsWith("/123");
        assertThat(second.getPostUrl()).endsWith("/456");
        assertThat(sameTask.getPostUrl()).isNull();
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
    }

    @Test
    void aLegacyOrphanCreditDoesNotBypassTheDeadline() {
        PublishingObligation obligation = PublishingObligation.createWithoutShipment(CAMPAIGN_ID, KOC_ID, BUSINESS_ID,
                1, 1, NOW.minus(Duration.ofDays(2)));
        obligation.confirmPost(NOW.minus(Duration.ofDays(2)));
        obligations.save(obligation);
        PublishedPost post = givenVerifiedPost(obligation);
        assertThatThrownBy(() -> service().confirmPublish(USER_ID, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.tiktok.com/@fixture/video/123")))
                .isInstanceOf(ConflictException.class);
        assertThat(post.getPostUrl()).isNull();
    }

    @Test
    void finalVerify_baiConTonTai_mentionKeyword_pass() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "Review son kem XYZ siêu mịn", null, List.of(), null, null, null, null));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, "son kem", null);

        assertThat(result.checked()).isEqualTo(1);
        assertThat(result.passed()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        assertThat(result.skipped()).isZero();
        assertThat(posts.rows.get(post.getId()).getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(posts.rows.get(post.getId()).getFinalVerifiedAt()).isEqualTo(NOW);
    }

    @Test
    void finalVerify_baiDaXoa_invalid() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, false, null, null, List.of(), null, null, null, null));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.checked()).isEqualTo(1);
        assertThat(posts.rows.get(post.getId()).getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(posts.rows.get(post.getId()).getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.POST_NOT_FOUND);
        assertThat(posts.rows.get(post.getId()).getFinalVerifiedAt()).isNull();
    }

    @Test
    void finalVerify_khongMentionSanPham_invalid() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "Video hoàn toàn không nhắc gì", null, List.of(), null, null, null, null));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, "son kem", null);

        assertThat(result.failed()).isEqualTo(1);
        assertThat(posts.rows.get(post.getId()).getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(posts.rows.get(post.getId()).getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.KEYWORD_MISMATCH);
    }

    @Test
    void finalVerify_chuaLinkTikTokOAth_fail() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.skipped()).isZero();
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.checked()).isEqualTo(1);

        // R9: post chuyển INVALID vì không verify được
        var posts = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(posts.get(0).getStatus()).isEqualTo(com.influencer.content.core.domain.model.PostStatus.INVALID);
    }

    @Test
    void finalVerify_urlHong_urlNotParseable_invalid() {
        givenConfirmedPost("https://www.tiktok.com/@koc");

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.skipped()).isZero();
        assertThat(result.checked()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        var rows = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(rows.get(0).getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(rows.get(0).getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.URL_NOT_PARSEABLE);
    }

    @Test
    void finalVerify_tokenHetHan_loiTamThoi_giuVerified() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH");

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.checked()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        var rows = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(rows.get(0).getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(rows.get(0).getFinalVerifiedAt()).isNull();
        assertThat(rows.get(0).getVerificationFailureReason()).isNull();
        assertThat(auditLog.logs).anyMatch(log -> log.getEventType()
                == com.influencer.content.core.domain.model.ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE);
    }

    @Test
    void finalVerify_outage_loiTamThoi_giuVerified() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new IllegalStateException("HTTP 503");

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        var rows = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(rows.get(0).getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(rows.get(0).getFinalVerifiedAt()).isNull();
        assertThat(auditLog.logs).anyMatch(log -> log.getPayloadSummary() != null
                && log.getPayloadSummary().contains("UPSTREAM_UNAVAILABLE"));
    }

    @Test
    void finalVerify_unlinkR9_invalidAccountUnlinked() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("NO_TIKTOK_ACCOUNT");

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.skipped()).isZero();
        var rows = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(rows.get(0).getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(rows.get(0).getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.ACCOUNT_UNLINKED);
        assertThat(reputation.calls).anyMatch(c -> c.endsWith("|false"));
    }

    @Test
    void finalVerify_engagementDuoiNguong_vanVerified() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        // rate = (2+1+1)/100*100 = 4 < 10
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "son kem XYZ", null, List.of(),
                        100, 2, 1, 1));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, "son kem",
                java.math.BigDecimal.TEN);

        assertThat(result.passed()).isEqualTo(1);
        assertThat(result.failed()).isZero();
        var rows = service().list(BUSINESS_ID, USER_ID, true, CAMPAIGN_ID);
        assertThat(rows.get(0).getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(rows.get(0).getFinalVerifiedAt()).isEqualTo(NOW);
        assertThat(rows.get(0).getVerificationFailureReason()).isNull();
        assertThat(performance.saved).isNotEmpty();
        assertThat(performance.saved.get(performance.saved.size() - 1).isPassed()).isFalse();
    }

    @Test
    void finalVerify_motBaiUrlHong_motBaiOk_demDung() {
        givenConfirmedPost("https://www.tiktok.com/@koc");
        PublishedPost ok = givenConfirmedPost("https://www.tiktok.com/@koc2/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, "Review son kem XYZ", null, List.of(),
                        null, null, null, null));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, "son kem", null);

        assertThat(result.checked()).isEqualTo(2);
        assertThat(result.passed()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(posts.rows.get(ok.getId()).getStatus()).isEqualTo(PostStatus.VERIFIED);
    }

    @Test
    void finalVerify_postChuaConfirmPublish_boQua() {
        givenVerifiedPost(givenObligation(1, 7));

        var result = service().finalVerifyCampaign(BUSINESS_ID, CAMPAIGN_ID, null, null);

        assertThat(result.checked()).isZero();
        assertThat(result.skipped()).isZero();
        assertThat(result.passed()).isZero();
    }

    @Test
    void finalVerify_businessKhac_khongAnhHuong() {
        givenConfirmedPost("https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, false, null, null, List.of(), null, null, null, null));

        var result = service().finalVerifyCampaign(UUID.randomUUID(), CAMPAIGN_ID, null, null);

        assertThat(result.checked()).isZero();
        assertThat(result.failed()).isZero();
    }

    @Test
    void reverify_success_chiCapNhatLastVerifiedAt() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                        null, null, null, null));

        assertThat(service().reverifyPublishedPosts(10)).isEqualTo(1);
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(post.getLastVerifiedAt()).isEqualTo(NOW);
        assertThat(post.getFinalVerifiedAt()).isNull();
        assertThat(post.getExternalPostId()).isEqualTo("7123456789012345678");
    }

    @Test
    void reverify_deleted_chuyenInvalidVaLuuReason() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, false, null, null, List.of(),
                        null, null, null, null));

        assertThat(service().reverifyPublishedPosts(10)).isEqualTo(1);
        assertThat(post.getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(post.getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.POST_NOT_FOUND);
    }

    @Test
    void reverify_outage_giuVerifiedDeRetry() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new IllegalStateException("timeout");

        assertThat(service().reverifyPublishedPosts(10)).isZero();
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(auditLog.logs).anyMatch(log -> log.getEventType()
                == com.influencer.content.core.domain.model.ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE);
        assertThat(auditLog.logs).anyMatch(log -> log.getPayloadSummary().contains("API_UNAVAILABLE"));
    }

    @Test
    void reverify_keysetDiQuaTatCaTrangVaKhongFindAll() {
        for (int i = 1; i <= 5; i++) {
            String id = "71234567890123456" + i;
            givenConfirmedPost("https://www.tiktok.com/@koc/video/" + id);
            tikTokVideos.byVideoId.put(id,
                    new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                            null, null, null, null));
        }

        assertThat(service().reverifyPublishedPosts(2)).isEqualTo(5);
        assertThat(posts.reverifyPageCalls).isEqualTo(3);
        assertThat(posts.findAllCalls).isZero();
    }

    @Test
    void reverify_loiMotBaiKhongDungCaLuot() {
        String failedId = "7123456789012345671";
        String okId = "7123456789012345672";
        PublishedPost failed = givenConfirmedPost("https://www.tiktok.com/@koc/video/" + failedId);
        PublishedPost ok = givenConfirmedPost("https://www.tiktok.com/@koc/video/" + okId);
        tikTokVideos.failures.put(failedId, new IllegalStateException("timeout"));
        tikTokVideos.byVideoId.put(okId,
                new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                        null, null, null, null));

        assertThat(service().reverifyPublishedPosts(10)).isEqualTo(1);
        assertThat(failed.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(ok.getLastVerifiedAt()).isEqualTo(NOW);
    }

    @Test
    void reverify_unlinkTheoR9_chuyenInvalidAccountUnlinked() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("ACCOUNT_UNLINKED");

        assertThat(service().reverifyPublishedPosts(10)).isEqualTo(1);
        assertThat(post.getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(post.getVerificationFailureReason()).isEqualTo(
                com.influencer.content.core.domain.model.PermanentFailureReason.ACCOUNT_UNLINKED);
    }

    @Test
    void dailyPerformance_keysetDiQuaTatCaTrangVaKhongFindAll() {
        for (int i = 1; i <= 5; i++) {
            String id = "81234567890123456" + i;
            givenConfirmedPost("https://www.tiktok.com/@koc/video/" + id);
            tikTokVideos.byVideoId.put(id,
                    new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                            100, 10, 2, 1));
        }

        assertThat(service().collectDailyPerformance(2)).isEqualTo(5);
        assertThat(posts.dailyPageCalls).isEqualTo(3);
        assertThat(posts.findAllCalls).isZero();
    }

    @Test
    void dailyPerformance_loiMotBaiKhongDungCaLuot() {
        String failedId = "8223456789012345671";
        String okId = "8223456789012345672";
        givenConfirmedPost("https://www.tiktok.com/@koc/video/" + failedId);
        givenConfirmedPost("https://www.tiktok.com/@koc/video/" + okId);
        tikTokVideos.failures.put(failedId, new IllegalStateException("HTTP 503"));
        tikTokVideos.byVideoId.put(okId,
                new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                        100, 10, 2, 1));

        assertThat(service().collectDailyPerformance(10)).isEqualTo(1);
        assertThat(auditLog.logs).anyMatch(log -> log.getEntityId() != null
                && log.getPayloadSummary() != null
                && log.getPayloadSummary().contains("API_UNAVAILABLE"));
    }

    @Test
    void payoutCheck_baiDaBiXoa_chanChiTienVaInvalidate() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/9123456789012345678");
        tikTokVideos.byVideoId.put("9123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, false, null, null, List.of(),
                        null, null, null, null));

        ManagePostUseCase.PayoutVerificationResult result =
                service().verifyForPayout(CAMPAIGN_ID, KOC_ID);

        assertThat(result.eligible()).isFalse();
        assertThat(result.reason()).isEqualTo("POST_NOT_FOUND");
        assertThat(post.getStatus()).isEqualTo(PostStatus.INVALID);
    }

    @Test
    void payoutCheck_urlHong_urlNotParseable() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc");

        var result = service().verifyForPayout(CAMPAIGN_ID, KOC_ID);

        assertThat(result.eligible()).isFalse();
        assertThat(result.reason()).isEqualTo("URL_NOT_PARSEABLE");
        assertThat(post.getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(post.getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.URL_NOT_PARSEABLE);
    }

    @Test
    void payoutCheck_tokenHetHan_khongDoiTrangThai() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/9123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH");

        var result = service().verifyForPayout(CAMPAIGN_ID, KOC_ID);

        assertThat(result.eligible()).isFalse();
        assertThat(result.reason()).isEqualTo("API_UNAVAILABLE");
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(post.getVerificationFailureReason()).isNull();
    }

    @Test
    void payoutCheck_unlink_chanChiTienVaInvalidate() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/9123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("NO_TIKTOK_ACCOUNT");

        var result = service().verifyForPayout(CAMPAIGN_ID, KOC_ID);

        assertThat(result.eligible()).isFalse();
        assertThat(result.reason()).isEqualTo("ACCOUNT_UNLINKED");
        assertThat(post.getStatus()).isEqualTo(PostStatus.INVALID);
        assertThat(post.getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.ACCOUNT_UNLINKED);
    }

    @Test
    void payoutCheck_baiNguonVanSong_ok_khongDoiStatus() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/9123456789012345678");
        tikTokVideos.byVideoId.put("9123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                        null, null, null, null));

        var result = service().verifyForPayout(CAMPAIGN_ID, KOC_ID);

        assertThat(result.eligible()).isTrue();
        assertThat(result.reason()).isNull();
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
    }

    @Test
    void reverify_urlHong_urlNotParseable_invalid() {
        PublishedPost post = givenConfirmedPost("https://www.tiktok.com/@koc");
        PublishedPost ok = givenConfirmedPost("https://www.tiktok.com/@koc2/video/7123456789012345678");
        tikTokVideos.byVideoId.put("7123456789012345678",
                new PlatformVideoQueryPort.VideoInfo(true, true, null, null, List.of(),
                        null, null, null, null));

        assertThat(service().reverifyPublishedPosts(10)).isEqualTo(2);
        assertThat(post.getStatus()).isEqualTo(com.influencer.content.core.domain.model.PostStatus.INVALID);
        assertThat(post.getVerificationFailureReason())
                .isEqualTo(com.influencer.content.core.domain.model.PermanentFailureReason.URL_NOT_PARSEABLE);
        assertThat(ok.getLastVerifiedAt()).isEqualTo(NOW);
    }

    @Test
    void reverify_tokenHetHan_giuVerified() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/7123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH");

        assertThat(service().reverifyPublishedPosts(10)).isZero();
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(post.getVerificationFailureReason()).isNull();
        assertThat(post.getLastVerifiedAt()).isEqualTo(NOW);
        assertThat(auditLog.logs).anyMatch(log -> log.getEventType()
                == com.influencer.content.core.domain.model.ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE);
    }

    @Test
    void dailyPerformance_tokenHetHan_changDoiTrangThai() {
        PublishedPost post = givenConfirmedPost(
                "https://www.tiktok.com/@koc/video/8123456789012345678");
        tikTokVideos.failure = new com.influencer.content.core.domain.exception
                .SocialVerificationUnavailableException("TOKEN_EXPIRED_NO_REFRESH");

        assertThat(service().collectDailyPerformance(10)).isZero();
        assertThat(post.getStatus()).isEqualTo(PostStatus.VERIFIED);
        assertThat(auditLog.logs).anyMatch(log -> log.getEventType()
                == com.influencer.content.core.domain.model.ContentAuditEventType.DAILY_SNAPSHOT_UNAVAILABLE);
    }

    // ===== fakes =====

    private static final class FakeDraftRepo implements DraftRepositoryPort {
        @Override public boolean hasUnownedDrafts(UUID campaignId) { return false; }
        @Override public void assignUnownedDrafts(UUID campaignId, UUID businessId) {
            throw new UnsupportedOperationException();
        }
        final Map<UUID, ContentDraft> rows = new HashMap<>();

        @Override public ContentDraft save(ContentDraft draft) { rows.put(draft.getId(), draft); return draft; }
        @Override public Optional<ContentDraft> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public List<ContentDraft> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream().filter(d -> campaignId.equals(d.getCampaignId())
                    && kocId.equals(d.getKocId())).toList();
        }
        @Override public List<ContentDraft> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(d -> campaignId.equals(d.getCampaignId())).toList();
        }
        @Override public List<ContentDraft> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(d -> businessId.equals(d.getBusinessId())).toList();
        }
        @Override public List<ContentDraft> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(d -> businessId.equals(d.getBusinessId())
                    && campaignId.equals(d.getCampaignId())).toList();
        }
        @Override public List<ContentDraft> findByKocId(UUID kocId) {
            return rows.values().stream().filter(d -> kocId.equals(d.getKocId())).toList();
        }
        @Override public List<ContentDraft> findAll() { return new ArrayList<>(rows.values()); }
        @Override public int findMaxVersion(UUID campaignId, UUID kocId) {
            return findByCampaignIdAndKocId(campaignId, kocId).stream()
                    .mapToInt(ContentDraft::getVersion).max().orElse(0);
        }
        @Override public boolean existsSubmitted(UUID campaignId, UUID kocId) {
            return findByCampaignIdAndKocId(campaignId, kocId).stream()
                    .anyMatch(d -> d.getStatus() == DraftStatus.SUBMITTED);
        }
        @Override public List<ContentDraft> findByTaskId(UUID taskId) {
            return rows.values().stream().filter(d -> taskId.equals(d.getTaskId())).toList();
        }
    }

    private static final class FakePostRepo implements PostRepositoryPort {
        final Map<UUID, PublishedPost> rows = new HashMap<>();
        int findAllCalls;
        int reverifyPageCalls;
        int dailyPageCalls;

        @Override public PublishedPost save(PublishedPost post) { rows.put(post.getId(), post); return post; }
        @Override public Optional<PublishedPost> findById(UUID id) { return Optional.ofNullable(rows.get(id)); }
        @Override public Optional<PublishedPost> findByDraftId(UUID draftId) {
            return rows.values().stream().filter(p -> draftId.equals(p.getDraftId())).findFirst();
        }
        @Override public Optional<PublishedPost> findByDraftIdAndPlatform(UUID draftId, PlatformType platform) {
            return rows.values().stream().filter(p -> draftId.equals(p.getDraftId()) && p.getPlatform() == platform).findFirst();
        }
        @Override public List<PublishedPost> findByCampaignId(UUID campaignId) {
            return rows.values().stream().filter(p -> campaignId.equals(p.getCampaignId())).toList();
        }
        @Override public List<PublishedPost> findByBusinessId(UUID businessId) {
            return rows.values().stream().filter(p -> businessId.equals(p.getBusinessId())).toList();
        }
        @Override public List<PublishedPost> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
            return rows.values().stream().filter(p -> businessId.equals(p.getBusinessId())
                    && campaignId.equals(p.getCampaignId())).toList();
        }
        @Override public List<PublishedPost> findByKocId(UUID kocId) {
            return rows.values().stream().filter(p -> kocId.equals(p.getKocId())).toList();
        }
        @Override public List<PublishedPost> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return rows.values().stream()
                    .filter(p -> campaignId.equals(p.getCampaignId()) && kocId.equals(p.getKocId()))
                    .toList();
        }
        @Override public boolean existsByPlatformAndPostUrlAndIdNot(PlatformType platform, String postUrl, UUID id) {
            return rows.values().stream().anyMatch(p -> !p.getId().equals(id)
                    && p.getPlatform() == platform
                    && postUrl.equals(p.getPostUrl()));
        }
        @Override public boolean existsByPlatformAndExternalPostIdAndIdNot(
                PlatformType platform, String externalPostId, UUID id) {
            return rows.values().stream().anyMatch(p -> !p.getId().equals(id)
                    && p.getPlatform() == platform
                    && externalPostId.equals(p.getExternalPostId()));
        }
        @Override public List<PublishedPost> findCandidatesForReverify(UUID lastId, int limit) {
            reverifyPageCalls++;
            return candidatePage(lastId, limit);
        }
        @Override public List<PublishedPost> findCandidatesForDailyPerformance(UUID lastId, int limit) {
            dailyPageCalls++;
            return candidatePage(lastId, limit);
        }
        private List<PublishedPost> candidatePage(UUID lastId, int limit) {
            return rows.values().stream()
                    .filter(p -> p.getStatus() == PostStatus.VERIFIED)
                    .filter(p -> p.getPostUrl() != null)
                    .filter(p -> p.getFinalVerifiedAt() == null)
                    .filter(p -> lastId == null || p.getId().compareTo(lastId) > 0)
                    .sorted(java.util.Comparator.comparing(PublishedPost::getId))
                    .limit(limit)
                    .toList();
        }
        @Override public List<PublishedPost> findPayoutCandidates(UUID campaignId, UUID kocId) {
            return rows.values().stream()
                    .filter(p -> campaignId.equals(p.getCampaignId()) && kocId.equals(p.getKocId()))
                    .filter(p -> p.getStatus() == PostStatus.VERIFIED && p.getPostUrl() != null)
                    .sorted(java.util.Comparator.comparing(PublishedPost::getId))
                    .toList();
        }
        @Override public List<PublishedPost> findAll() {
            findAllCalls++;
            return new ArrayList<>(rows.values());
        }
    }

    private static final class FakeTikTokVideos implements PlatformVideoQueryPort {
        final Map<String, VideoInfo> byVideoId = new HashMap<>();
        final Map<String, RuntimeException> failures = new HashMap<>();
        RuntimeException failure;

        @Override public com.influencer.content.core.domain.model.PlatformType platform() {
            return com.influencer.content.core.domain.model.PlatformType.TIKTOK;
        }

        @Override public VideoInfo fetchVideoInfo(UUID kocId, String videoId) {
            if (failure != null) {
                throw failure;
            }
            if (failures.containsKey(videoId)) {
                throw failures.get(videoId);
            }
            return byVideoId.getOrDefault(videoId, "123".equals(videoId)
                    ? new VideoInfo(true, true, null, null, List.of(), null, null, null, null)
                    : new VideoInfo(false, false, null, null, List.of(), null, null, null, null));
        }
    }

    private static final class FakeCheckRepo implements ComplianceCheckRepositoryPort {
        final List<ComplianceCheck> saved = new ArrayList<>();

        @Override public List<ComplianceCheck> saveAll(List<ComplianceCheck> checks) { saved.addAll(checks); return checks; }
        @Override public List<ComplianceCheck> findByPostId(UUID postId) { return List.copyOf(saved); }
        @Override public java.util.Optional<ComplianceCheck> findLatestFail(UUID postId, ComplianceRuleType ruleType) {
            return saved.stream()
                    .filter(c -> c.getPostId().equals(postId)
                            && c.getRuleType() == ruleType
                            && c.getResult() == CheckResult.FAIL)
                    .max(java.util.Comparator.comparing(ComplianceCheck::getCheckedAt));
        }
    }

    private static final class FakeObligationRepo implements ObligationRepositoryPort {
        final List<PublishingObligation> saved = new ArrayList<>();

        @Override public PublishingObligation save(PublishingObligation obligation) { saved.removeIf(o -> o.getId().equals(obligation.getId())); saved.add(obligation); return obligation; }
        @Override public Optional<PublishingObligation> findById(UUID id) {
            return saved.stream().filter(o -> o.getId().equals(id)).findFirst();
        }
        @Override public Optional<PublishingObligation> findByShipmentId(UUID shipmentId) {
            return saved.stream().filter(o -> o.getShipmentId().equals(shipmentId)).findFirst();
        }
        @Override public Optional<PublishingObligation> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
            return saved.stream().filter(o -> o.getCampaignId().equals(campaignId)
                    && o.getKocId().equals(kocId)).findFirst();
        }
        @Override public List<PublishingObligation> findByCampaignId(UUID campaignId) {
            return saved.stream().filter(o -> o.getCampaignId().equals(campaignId)).toList();
        }
        @Override public List<PublishingObligation> findByKocId(UUID kocId) {
            return saved.stream().filter(o -> o.getKocId().equals(kocId)).toList();
        }
        @Override public List<PublishingObligation> findOverdue(Instant now) {
            return saved.stream().filter(o -> o.getStatus() == ObligationStatus.OPEN
                    && o.getDeadline().isBefore(now)).toList();
        }
    }

    private static final class FakeKocResolve implements KocResolvePort {
        final UUID userId;
        UUID mappedKocId;

        FakeKocResolve(UUID userId, UUID kocId) {
            this.userId = userId;
            this.mappedKocId = kocId;
        }

        @Override public UUID resolveKocId(UUID userId) {
            if (!this.userId.equals(userId)) {
                throw new OperationNotPermittedException("Không phân giải được KOC từ userId");
            }
            return mappedKocId;
        }
    }

    private static final class FakeEventBus implements EventBusPort {
        final List<PostPublishedEvent> events = new ArrayList<>();

        @Override public void publish(PostPublishedEvent event) { events.add(event); }
    }

    private static final class FakeShipmentRepo implements ShipmentRepositoryPort {
        final List<SampleShipment> saved = new ArrayList<>();

        @Override public SampleShipment save(SampleShipment shipment) {
            saved.removeIf(s -> s.getId().equals(shipment.getId()));
            saved.add(shipment);
            return shipment;
        }
        @Override public Optional<SampleShipment> findById(UUID id) {
            java.util.Objects.requireNonNull(id, "shipment id must not be null");
            return saved.stream().filter(s -> s.getId().equals(id)).findFirst();
        }
        @Override public List<SampleShipment> findByCampaignId(UUID campaignId) { return List.of(); }
        @Override public List<SampleShipment> findByBusinessId(UUID businessId) { return List.of(); }
        @Override public List<SampleShipment> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) { return List.of(); }
        @Override public List<SampleShipment> findAll() { return List.copyOf(saved); }
        @Override public List<SampleShipment> findByKocId(UUID kocId) { return List.of(); }
        @Override public void deleteById(UUID id) { saved.removeIf(s -> s.getId().equals(id)); }
        @Override public boolean existsByCampaignIdAndKocId(UUID campaignId, UUID kocId) { return false; }
        @Override public boolean existsDeliveredByCampaignIdAndKocId(UUID campaignId, UUID kocId) { return false; }
        @Override public Optional<SampleShipment> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId) { return Optional.empty(); }
    }

    private static final class FakeAgreementPort implements CampaignAgreementPort {
        @Override public com.influencer.content.core.domain.model.KocCampaignTerm saveTerm(com.influencer.content.core.domain.model.KocCampaignTerm term) { return term; }
        @Override public java.util.Optional<com.influencer.content.core.domain.model.KocCampaignTerm> findLatestTerm(UUID campaignId) { return java.util.Optional.empty(); }
        @Override public com.influencer.content.core.domain.model.KocAgreement saveAgreement(com.influencer.content.core.domain.model.KocAgreement agreement) { return agreement; }
        @Override public boolean existsJoined(UUID campaignId, UUID kocId) { return true; }
    }

    private static final class FakeAuditLog implements ContentAuditLogPort {
        final java.util.ArrayList<com.influencer.content.core.domain.model.ContentAuditLog> logs = new java.util.ArrayList<>();
        @Override public void append(com.influencer.content.core.domain.model.ContentAuditLog log) { logs.add(log); }
    }

    private static final class FakePerformanceRepo
            implements com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort {
        final java.util.ArrayList<com.influencer.content.core.domain.model.PostPerformanceSnapshot> saved = new java.util.ArrayList<>();
        UUID lastBaselineKocId;
        PlatformType lastBaselinePlatform;
        UUID lastExcludedPostId;
        Instant lastPublishedBefore;
        @Override public void save(com.influencer.content.core.domain.model.PostPerformanceSnapshot snapshot) { saved.add(snapshot); }
        @Override public java.util.List<com.influencer.content.core.domain.model.PostPerformanceSnapshot> findByPostId(java.util.UUID postId) {
            return saved.stream().filter(s -> s.getPostId().equals(postId)).toList();
        }
        @Override public java.util.List<com.influencer.content.core.domain.model.PostPerformanceSnapshot> findDailyBaseline(
                UUID kocId, PlatformType platform, UUID excludedPostId, Instant publishedBefore) {
            lastBaselineKocId = kocId;
            lastBaselinePlatform = platform;
            lastExcludedPostId = excludedPostId;
            lastPublishedBefore = publishedBefore;
            return java.util.List.of();
        }
    }

    private static final class FakeKocReputation
            implements com.influencer.content.core.application.port.out.KocReputationPort {
        final java.util.ArrayList<String> calls = new java.util.ArrayList<>();
        @Override public void updateReputation(java.util.UUID kocId, java.math.BigDecimal engagementRate, boolean passed) {
            calls.add(kocId + "|" + (engagementRate == null ? "-" : engagementRate.toPlainString()) + "|" + passed);
        }
    }
}
