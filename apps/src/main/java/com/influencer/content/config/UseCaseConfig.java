package com.influencer.content.config;

import com.influencer.content.core.application.service.TaskViewService;
import com.influencer.content.core.application.port.in.GetTaskViewQuery;
import com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase;
import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import com.influencer.content.core.application.port.in.RunComplianceUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.CampaignFinancePort;
import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.EventBusPort;
import com.influencer.content.core.application.port.out.FeedbackRepositoryPort;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.InventoryRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.KpiRepositoryPort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.out.ShipmentRepositoryPort;
import com.influencer.content.core.application.service.CampaignAgreementService;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.application.service.ComplianceService;
import com.influencer.content.core.application.service.DraftService;
import com.influencer.content.core.application.service.DraftVideoRetentionService;
import com.influencer.content.core.application.service.InventoryService;
import com.influencer.content.core.application.service.KpiService;
import com.influencer.content.core.application.service.PostService;
import com.influencer.content.core.application.service.ShipmentService;
import com.influencer.content.infra.event.SyncEventBus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;

/** Wiring use case beans (core thuan Java — khong annotation cua Spring). */
@Configuration
public class UseCaseConfig {

    @Bean
    com.influencer.content.core.application.service.EngagementRuleAuditService engagementRuleAuditService(
            com.influencer.content.core.application.port.out.PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
            com.influencer.content.core.application.port.out.EngagementRuleAuditStore store,
            com.influencer.content.core.application.port.out.PostEngagementAuditPort ai, java.time.Clock clock) {
        return new com.influencer.content.core.application.service.EngagementRuleAuditService(posts, performance, store, ai, clock);
    }
    @org.springframework.context.annotation.Bean
    com.influencer.content.core.application.service.YouTubeAnalyticsService youTubeAnalyticsService(
            com.influencer.content.core.application.port.in.ManagePostUseCase posts,
            com.influencer.content.core.application.port.out.YouTubeQueuePort jobs,
            com.influencer.content.core.application.port.out.YouTubeAnalyticsCachePort cache,
            com.influencer.content.core.application.port.out.YouTubeGatewayPort google, java.time.Clock clock) {
        return new com.influencer.content.core.application.service.YouTubeAnalyticsService(posts,jobs,cache,google,clock);
    }
    @org.springframework.context.annotation.Bean
    com.influencer.content.core.application.service.YouTubePublishingService youTubePublishingService(
            com.influencer.content.core.application.port.in.ManageDraftUseCase drafts,
            com.influencer.content.core.application.port.in.ManagePostUseCase posts,
            com.influencer.content.core.application.port.out.PostRepositoryPort repository,
            com.influencer.content.core.application.port.out.CampaignAgreementPort agreements,
            com.influencer.content.core.application.port.out.KocResolvePort kocs,
            com.influencer.content.core.application.port.out.YouTubeQueuePort queue,
            com.influencer.content.core.application.port.out.YouTubeGatewayPort provider,
            com.influencer.content.core.application.port.out.YouTubeDraftMediaPort media,
            java.time.Clock clock,
            @org.springframework.beans.factory.annotation.Value("${app.youtube.publishing-enabled:false}") boolean enabled,
            com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard,
            com.influencer.content.core.application.port.out.CampaignInternalStatusPort campaignStatuses) {
        return new com.influencer.content.core.application.service.YouTubePublishingService(drafts, posts, repository,
                agreements, kocs, queue, provider, media, clock, enabled, campaignGuard, campaignStatuses);
    }

    @Bean
    com.influencer.content.core.application.service.TikTokDirectPostService tikTokDirectPosts(
            ManageDraftUseCase drafts, KocResolvePort kocs, CampaignAgreementPort agreements,
            com.influencer.content.core.application.port.out.TikTokAttemptPort attempts,
            com.influencer.content.core.application.port.out.TikTokMediaUrlPort media,
            com.influencer.content.core.application.port.out.TikTokDirectPostPort provider, java.time.Clock clock,
            com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        return new com.influencer.content.core.application.service.TikTokDirectPostService(
                drafts, kocs, agreements, attempts, media, provider, clock, campaignGuard);
    }

    /** Campaign CANCELLED / COMPLETED → chặn nộp bài, duyệt bài, đăng bài (422); campaign-service lỗi → 503. */
    @Bean
    com.influencer.content.core.application.service.CampaignOpenGuard campaignOpenGuard(
            com.influencer.content.core.application.port.out.CampaignStatusPort statuses) {
        return new com.influencer.content.core.application.service.CampaignOpenGuard(statuses);
    }

    @Bean
    java.time.Clock clock() {
        return java.time.Clock.systemUTC();
    }

@Bean
    ManageCampaignAgreementUseCase manageCampaignAgreementUseCase(CampaignAgreementPort port,
                                                                    KocResolvePort kocResolve,
                                                                    ContentAuditLogPort auditLog,
                                                                    ObligationRepositoryPort obligations,
                                                                    java.time.Clock clock,
                                                                    CampaignOpenGuard campaignGuard) {
        return new CampaignAgreementService(port, kocResolve, auditLog, obligations, clock, campaignGuard);
    }

    @Bean
    ManageInventoryUseCase manageInventoryUseCase(InventoryRepositoryPort inventories,
                                                  ContentAuditLogPort auditLog,
                                                  CampaignOpenGuard campaignGuard) {
        return new InventoryService(inventories, auditLog, campaignGuard);
    }

    @Bean
    ManageShipmentUseCase manageShipmentUseCase(ShipmentRepositoryPort shipments,
                                                InventoryRepositoryPort inventories,
                                                KocResolvePort kocResolve,
                                                ObligationRepositoryPort obligations,
                                                CampaignAgreementPort agreements,
                                                ContentAuditLogPort auditLog,
                                                java.time.Clock clock,
                                                CampaignOpenGuard campaignGuard) {
        return new ShipmentService(shipments, inventories, kocResolve, obligations, agreements,
                auditLog, clock, campaignGuard);
    }

    @Bean
    ManageDraftUseCase manageDraftUseCase(DraftRepositoryPort drafts,
                                          FeedbackRepositoryPort feedbacks,
                                          ShipmentRepositoryPort shipments,
                                          KocResolvePort kocResolve,
                                          CampaignAgreementPort agreements,
                                          CampaignOwnerPort campaignOwners,
                                          FileUploadServicePort fileUploadService,
                                          ContentAuditLogPort auditLog,
                                          @Value("${app.draft-video.inactivity-days:90}") long inactivityDays,
                                          com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        return new DraftService(drafts, feedbacks, shipments, kocResolve, agreements, campaignOwners,
                fileUploadService, auditLog, campaignGuard, java.time.Duration.ofDays(inactivityDays));
    }

    /** KOC thay tệp bản nháp đang chờ duyệt; tệp cũ xoá qua outbox upload.file-replaced. */
    @Bean
    com.influencer.content.core.application.port.in.ReplaceDraftFileUseCase replaceDraftFileUseCase(
            DraftRepositoryPort drafts, KocResolvePort kocResolve, FileUploadServicePort fileUploadService,
            com.influencer.content.core.application.port.out.DraftFileReplacementPort replacement,
            ContentAuditLogPort auditLog, java.time.Clock clock,
            com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        return new com.influencer.content.core.application.service.DraftFileReplaceService(drafts, kocResolve,
                fileUploadService, replacement, auditLog, clock, campaignGuard);
    }

    /** AI kiểm tra bản nháp (koc-scoring) — chỉ tham khảo, không đổi trạng thái bản nháp. */
    @Bean
    com.influencer.content.core.application.port.in.DraftAiReviewUseCase draftAiReviewUseCase(
            ManageDraftUseCase drafts,
            com.influencer.content.core.application.port.out.DraftAiReviewRepositoryPort reviews,
            com.influencer.content.core.application.port.out.DraftBriefPort briefs,
            FileUploadServicePort fileUploadService,
            com.influencer.content.core.application.port.out.AiContentCheckPort ai,
            java.time.Clock clock,
            com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        return new com.influencer.content.core.application.service.DraftAiReviewService(drafts, reviews, briefs,
                fileUploadService, ai, clock, campaignGuard);
    }

    @Bean
    com.influencer.content.core.application.port.in.CleanupDraftVideosUseCase cleanupDraftVideosUseCase(
            DraftRepositoryPort drafts,
            com.influencer.content.core.application.port.out.PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.FileUploadServicePort uploads,
            com.influencer.content.core.application.port.out.CampaignInternalStatusPort campaigns,
            com.influencer.content.core.application.port.out.DisputeStatusPort disputes,
            ContentAuditLogPort auditLog) {
        return new com.influencer.content.core.application.service.DraftVideoCleanupService(
                drafts, posts, uploads, campaigns, disputes, auditLog);
    }

    @Bean
    ManageDraftVideoRetentionUseCase manageDraftVideoRetentionUseCase(
            DraftRepositoryPort drafts, ContentAuditLogPort auditLog, java.time.Clock clock,
            @Value("${app.draft-video.terminal-campaign-days:30}") long terminalDays,
            @Value("${app.draft-video.deleted-koc-days:30}") long deletedKocDays) {
        return new DraftVideoRetentionService(drafts, auditLog, clock,
                java.time.Duration.ofDays(terminalDays), java.time.Duration.ofDays(deletedKocDays));
    }

    @Bean
    ManagePostUseCase managePostUseCase(DraftRepositoryPort drafts,
                                        PostRepositoryPort posts,
                                        ComplianceCheckRepositoryPort checks,
                                        KocResolvePort kocResolve,
                                        EventBusPort eventBus,
                                        ObligationRepositoryPort obligations,
                                        java.util.List<com.influencer.content.core.application.port.out.PlatformVideoQueryPort> videoQueryAdapters,
                                        ShipmentRepositoryPort shipments,
                                        CampaignAgreementPort agreements,
                                        com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                                        com.influencer.content.core.application.port.out.KocReputationPort reputation,
                                        com.influencer.content.core.application.port.out.PlatformCapabilityPort platformCapabilities,
                                        com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort rateLimiter,
                                        com.influencer.content.core.application.port.out.BatchTransactionPort batchTransactions,
                                        com.influencer.content.core.application.port.out.PostCaptionPort captions,
                                        ContentAuditLogPort auditLog,
                                        ComplianceFlagResolutionRepositoryPort flagResolutions,
                                        @Value("${app.post-verification.anomaly-min-age-days:7}")
                                        long anomalyMinAgeDays,
                                        @Value("${app.draft-video.published-days:30}")
                                        long videoPublishedDays,
                                        java.time.Clock clock,
                                        com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        java.util.Map<com.influencer.content.core.domain.model.PlatformType,
                com.influencer.content.core.application.port.out.PlatformVideoQueryPort> registry =
                videoQueryAdapters.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                        com.influencer.content.core.application.port.out.PlatformVideoQueryPort::platform,
                        a -> a));
        return new PostService(drafts, posts, checks, kocResolve, eventBus, obligations,
                registry, shipments, agreements, performance, reputation, auditLog, clock,
                platformCapabilities, java.time.Duration.ofDays(anomalyMinAgeDays), rateLimiter,
                batchTransactions, java.time.Duration.ofDays(videoPublishedDays), captions,
                flagResolutions, campaignGuard);
    }

    @Bean
    com.influencer.content.core.application.port.in.AuditEngagementUseCase auditEngagementUseCase(
            PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
            com.influencer.content.core.application.port.out.PostCaptionPort captions,
            com.influencer.content.core.application.port.out.PostEngagementAuditRepositoryPort audits,
            com.influencer.content.core.application.port.out.PostEngagementAuditPort ai,
            KocResolvePort kocResolve, java.time.Clock clock) {
        return new com.influencer.content.core.application.service.EngagementAuditService(
                posts, performance, captions, audits, ai, kocResolve, clock);
    }

    /** Bình luận công khai của bài đã đăng (provider bên thứ ba, cache 1 giờ). */
    @Bean
    com.influencer.content.core.application.port.in.FetchPostCommentsUseCase fetchPostCommentsUseCase(
            PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.PostCommentRepositoryPort comments,
            com.influencer.content.core.application.port.out.TikTokCommentPort provider,
            KocResolvePort kocResolve, java.time.Clock clock,
            @Value("${app.tiktok-comments.cache-ttl-hours:24}") long cacheTtlHours) {
        return new com.influencer.content.core.application.service.PostCommentService(
                posts, comments, provider, kocResolve,
                java.time.Duration.ofHours(Math.max(1, cacheTtlHours)), clock);
    }

    @Bean
    com.influencer.content.core.application.port.in.RefreshPostMetricsUseCase refreshPostMetricsUseCase(
            PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
            com.influencer.content.core.application.port.out.PostCaptionPort captions,
            java.util.List<com.influencer.content.core.application.port.out.PlatformVideoQueryPort> videoQueryAdapters,
            com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort rateLimiter,
            KocResolvePort kocResolve, java.time.Clock clock) {
        java.util.Map<com.influencer.content.core.domain.model.PlatformType,
                com.influencer.content.core.application.port.out.PlatformVideoQueryPort> registry =
                videoQueryAdapters.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                        com.influencer.content.core.application.port.out.PlatformVideoQueryPort::platform,
                        a -> a));
        return new com.influencer.content.core.application.service.RefreshPostMetricsService(
                posts, performance, captions, registry, rateLimiter, kocResolve, clock);
    }

    /** Job đo KPI nhiệm vụ (đăng + 7 ngày) → campaign-service. */
    @Bean
    com.influencer.content.core.application.port.in.ReportTaskKpiUseCase reportTaskKpiUseCase(
            com.influencer.content.core.application.port.out.TaskKpiPostPort taskPosts,
            com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
            java.util.List<com.influencer.content.core.application.port.out.PlatformVideoQueryPort> videoQueryAdapters,
            com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort rateLimiter,
            com.influencer.content.core.application.port.out.CampaignTaskKpiPort campaign,
            java.time.Clock clock) {
        java.util.Map<com.influencer.content.core.domain.model.PlatformType,
                com.influencer.content.core.application.port.out.PlatformVideoQueryPort> registry =
                videoQueryAdapters.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                        com.influencer.content.core.application.port.out.PlatformVideoQueryPort::platform,
                        a -> a));
        return new com.influencer.content.core.application.service.TaskKpiReportService(
                taskPosts, performance, registry, rateLimiter, campaign, clock);
    }

    @Bean
    com.influencer.content.core.application.port.in.AiIngestUseCase aiIngestUseCase(
            com.influencer.content.core.application.port.out.AiIngestSourcePort source,
            com.influencer.content.core.application.port.out.AiScoringPort ai,
            com.influencer.content.core.application.port.out.AiSyncCursorPort cursors,
            java.time.Clock clock,
            @Value("${app.ai.batch-size:500}") int batchSize) {
        return new com.influencer.content.core.application.service.AiIngestService(
                source, ai, cursors, clock, batchSize);
    }

    /** Bảng "Bài đã đăng" của Business ở Campaign Detail (số liệu latest_* + KOC identity). */
    @Bean
    com.influencer.content.core.application.port.in.GetCampaignPublishedPostMetricsUseCase
    getCampaignPublishedPostMetricsUseCase(
            PostRepositoryPort posts,
            com.influencer.content.core.application.port.out.CampaignOwnerPort campaignOwners,
            com.influencer.content.core.application.port.out.KocIdentityPort kocIdentities) {
        return new com.influencer.content.core.application.service.CampaignPublishedPostMetricsService(
                posts, campaignOwners, kocIdentities);
    }

    @Bean
    RunComplianceUseCase runComplianceUseCase(PostRepositoryPort posts,
                                               ComplianceCheckRepositoryPort checks,
                                               ComplianceFlagResolutionRepositoryPort flagResolutions) {
        return new ComplianceService(posts, checks, flagResolutions);
    }

    @Bean
    EventBusPort eventBusPort(RunComplianceUseCase complianceService) {
        return new SyncEventBus(complianceService);
    }

    @Bean
    ManageCampaignKpiUseCase manageCampaignKpiUseCase(KpiRepositoryPort kpiRepo,
                                                       PostRepositoryPort postRepo,
                                                       ClickEventRepositoryPort clickRepo,
                                                       PostPerformanceRepositoryPort perfRepo,
                                                       CampaignFinancePort financePort) {
        return new KpiService(kpiRepo, postRepo, clickRepo, perfRepo, financePort);
    }

    /** F15 — task view computed từ obligation + draft + post. */
    @Bean
    GetTaskViewQuery getTaskViewQuery(ObligationRepositoryPort obligations,
                                      DraftRepositoryPort drafts,
                                      PostRepositoryPort posts) {
        return new TaskViewService(obligations, drafts, posts);
    }
}
