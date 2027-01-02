package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.ContentAuditLogPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.EventBusPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.PostPublishedEvent;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.application.port.out.PlatformCapabilityPort;
import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.application.port.out.BatchTransactionPort;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.SocialVerificationUnavailableException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ContentAuditEventType;
import com.influencer.content.core.domain.model.ContentAuditLog;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PermanentFailureReason;
import com.influencer.content.core.domain.service.SocialPostUrlParser;
import com.influencer.content.core.domain.service.SsrfValidator;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Bài đăng MXH + compliance check.
 *
 * <p>BR-4.1: chỉ publish draft APPROVED, mỗi draft tối đa 1 post
 * (chỉnh sửa đi qua republish của post INVALID).</p>
 *
 * <p>BR-4.3: mọi rule PASS → VERIFIED; có FAIL → INVALID và KOC được
 * đăng lại (republish) để sửa — không tính hoàn thành cho tới khi đạt.</p>
 */
public class PostService implements ManagePostUseCase {

    private final DraftRepositoryPort drafts;
    private final PostRepositoryPort posts;
    private final ComplianceCheckRepositoryPort checks;
    private final KocResolvePort kocResolve;
    private final EventBusPort eventBus;
    private final ContentAuditLogPort auditLog;
    private final com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations;
    private final java.util.Map<com.influencer.content.core.domain.model.PlatformType,
            PlatformVideoQueryPort> videoQueries;
    private final com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments;
    private final CampaignAgreementPort agreements;
    private final com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance;
    private final com.influencer.content.core.application.port.out.KocReputationPort reputation;
    private final java.time.Clock clock;
    private final PlatformCapabilityPort platformCapabilities;
    private final java.time.Duration anomalyMinimumPostAge;
    private final PlatformApiRateLimiterPort rateLimiter;
    private final BatchTransactionPort batchTransactions;
    private final java.time.Duration videoPublishedRetention;
    /** Caption mới nhất của bài, gửi sang AI tính độ hợp ngách. */
    private final com.influencer.content.core.application.port.out.PostCaptionPort captions;
    private final ComplianceFlagResolutionRepositoryPort flagResolutions;
    /** Campaign đã dừng / kết thúc → chặn đăng bài, đăng lại, gửi link bài do KOC gọi. */
    private final CampaignOpenGuard campaignGuard;

    public PostService(DraftRepositoryPort drafts,
                       PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks,
                       KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<com.influencer.content.core.domain.model.PlatformType,
                               PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog,
                       java.time.Clock clock) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, () -> {
                    java.util.EnumMap<PlatformType, PlatformCapabilityPort.Capability> defaults =
                            new java.util.EnumMap<>(PlatformType.class);
                    for (PlatformType p : PlatformType.values()) defaults.put(p,
                            new PlatformCapabilityPort.Capability(p, p.name(), true, p == PlatformType.TIKTOK));
                    return java.util.Map.copyOf(defaults);
                }, java.time.Duration.ofDays(7), PlatformApiRateLimiterPort.NO_OP,
                BatchTransactionPort.NO_OP);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                java.time.Duration.ofDays(7), PlatformApiRateLimiterPort.NO_OP,
                BatchTransactionPort.NO_OP);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                anomalyMinimumPostAge, PlatformApiRateLimiterPort.NO_OP,
                BatchTransactionPort.NO_OP);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                anomalyMinimumPostAge, rateLimiter, BatchTransactionPort.NO_OP);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter,
                       BatchTransactionPort batchTransactions) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                anomalyMinimumPostAge, rateLimiter, batchTransactions, java.time.Duration.ofDays(30));
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter,
                       BatchTransactionPort batchTransactions,
                       java.time.Duration videoPublishedRetention) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                anomalyMinimumPostAge, rateLimiter, batchTransactions, videoPublishedRetention,
                com.influencer.content.core.application.port.out.PostCaptionPort.NO_OP);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter,
                       BatchTransactionPort batchTransactions,
                       java.time.Duration videoPublishedRetention,
                       com.influencer.content.core.application.port.out.PostCaptionPort captions) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments,
                agreements, performance, reputation, auditLog, clock, platformCapabilities,
                anomalyMinimumPostAge, rateLimiter, batchTransactions, videoPublishedRetention,
                captions, ComplianceFlagResolutionRepositoryPort.NO_OP);
    }

    /**
     * CHỈ DÙNG CHO TEST: không kiểm trạng thái campaign (fail-open). Bean chạy thật (UseCaseConfig)
     * phải dùng constructor có {@link CampaignOpenGuard}.
     */
    @Deprecated
    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter,
                       BatchTransactionPort batchTransactions,
                       java.time.Duration videoPublishedRetention,
                       com.influencer.content.core.application.port.out.PostCaptionPort captions,
                       ComplianceFlagResolutionRepositoryPort flagResolutions) {
        this(drafts, posts, checks, kocResolve, eventBus, obligations, videoQueries, shipments, agreements,
                performance, reputation, auditLog, clock, platformCapabilities, anomalyMinimumPostAge, rateLimiter,
                batchTransactions, videoPublishedRetention, captions, flagResolutions, CampaignOpenGuard.UNCHECKED);
    }

    public PostService(DraftRepositoryPort drafts, PostRepositoryPort posts,
                       ComplianceCheckRepositoryPort checks, KocResolvePort kocResolve,
                       EventBusPort eventBus,
                       com.influencer.content.core.application.port.out.ObligationRepositoryPort obligations,
                       java.util.Map<PlatformType, PlatformVideoQueryPort> videoQueries,
                       com.influencer.content.core.application.port.out.ShipmentRepositoryPort shipments,
                       CampaignAgreementPort agreements,
                       com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort performance,
                       com.influencer.content.core.application.port.out.KocReputationPort reputation,
                       ContentAuditLogPort auditLog, java.time.Clock clock,
                       PlatformCapabilityPort platformCapabilities,
                       java.time.Duration anomalyMinimumPostAge,
                       PlatformApiRateLimiterPort rateLimiter,
                       BatchTransactionPort batchTransactions,
                       java.time.Duration videoPublishedRetention,
                       com.influencer.content.core.application.port.out.PostCaptionPort captions,
                       ComplianceFlagResolutionRepositoryPort flagResolutions,
                       CampaignOpenGuard campaignGuard) {
        this.campaignGuard = Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.captions = Objects.requireNonNull(captions, "captions");
        this.flagResolutions = Objects.requireNonNull(flagResolutions, "flagResolutions");
        this.drafts = drafts;
        this.posts = posts;
        this.checks = checks;
        this.kocResolve = kocResolve;
        this.eventBus = eventBus;
        this.obligations = obligations;
        this.videoQueries = Objects.requireNonNull(videoQueries, "videoQueries");
        this.shipments = shipments;
        this.agreements = agreements;
        this.performance = Objects.requireNonNull(performance, "performance");
        this.reputation = Objects.requireNonNull(reputation, "reputation");
        this.auditLog = auditLog;
        this.clock = clock;
        this.platformCapabilities = Objects.requireNonNull(platformCapabilities, "platformCapabilities");
        this.anomalyMinimumPostAge = Objects.requireNonNull(anomalyMinimumPostAge, "anomalyMinimumPostAge");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.batchTransactions = Objects.requireNonNull(batchTransactions, "batchTransactions");
        this.videoPublishedRetention = Objects.requireNonNull(videoPublishedRetention, "videoPublishedRetention");
        if (anomalyMinimumPostAge.isNegative()) {
            throw new IllegalArgumentException("anomalyMinimumPostAge không được âm");
        }
    }

    @Override
    public PublishedPost publish(UUID callerUserId, PublishCommand command) {
        requireEnabled(command.platform(), platformCapabilities.getCapabilities());
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        ContentDraft draft = drafts.findById(command.draftId())
                .orElseThrow(() -> new DraftNotFoundException("Không tìm thấy draft " + command.draftId()));
        if (!kocId.equals(draft.getKocId())) {
            throw new OperationNotPermittedException("Bạn không sở hữu draft này");
        }
        campaignGuard.assertOpen(draft.getCampaignId());
        // BIZ-12 — KOC phải joined campaign.
        if (!agreements.existsJoined(draft.getCampaignId(), kocId)) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể publish");
        }
        if (draft.getStatus() != DraftStatus.APPROVED) {
            throw new ConflictException("BR-4.1: chỉ được đăng bài từ draft đã được doanh nghiệp APPROVED");
        }
        if (posts.findByDraftIdAndPlatform(draft.getId(), command.platform()).isPresent()) {
            throw new ConflictException("Draft này đã có bài đăng — dùng republish để đăng lại");
        }
        // A5 — gắn nghĩa vụ đăng bài của shipment (nếu KOC đã nhận hàng).
        UUID obligationId = obligations.findByCampaignIdAndKocId(draft.getCampaignId(), kocId)
                .map(com.influencer.content.core.domain.model.PublishingObligation::getId)
                .orElse(null);
        PublishedPost post = PublishedPost.create(draft.getId(), draft.getCampaignId(),
                draft.getBusinessId(), kocId, command.platform(), obligationId, clock.instant());
        PublishedPost saved = posts.save(post);
        eventBus.publish(new PostPublishedEvent(saved.getId(), kocId));
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_POST, saved.getId(),
                ContentAuditEventType.POST_PUBLISHED, null, saved.getStatus().name(),
                callerUserId,
                ContentAuditLog.json("platform", saved.getPlatform(),
                        "campaignId", saved.getCampaignId()),
                clock.instant()));
        return requirePost(saved.getId());
    }

    @Override
    public PublishedPost republish(UUID callerUserId, UUID postId, RepublishCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        PublishedPost post = requirePost(postId);
        if (!kocId.equals(post.getKocId())) {
            throw new PostNotFoundException("Không tìm thấy post " + postId);
        }
        campaignGuard.assertOpen(post.getCampaignId());
        // BIZ-12 — KOC phải joined campaign.
        if (!agreements.existsJoined(post.getCampaignId(), kocId)) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể republish");
        }
        post.republish(clock.instant());
        PublishedPost saved = posts.save(post);
        eventBus.publish(new PostPublishedEvent(saved.getId(), kocId));
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_POST, saved.getId(),
                ContentAuditEventType.POST_REPUBLISHED,
                PostStatus.INVALID.name(), PostStatus.PENDING_CHECK.name(),
                callerUserId,
                ContentAuditLog.json("campaignId", saved.getCampaignId()),
                clock.instant()));
        return requirePost(saved.getId());
    }

    @Override
    public ConfirmPublishResult confirmPublish(UUID callerUserId, UUID postId, ConfirmPublishCommand command) {
        // Kiểm campaign NGOÀI transaction khoá dòng post (gọi HTTP sang campaign-service).
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        PublishedPost post = requirePost(postId);
        if (!kocId.equals(post.getKocId())) {
            throw new PostNotFoundException("Không tìm thấy post " + postId);
        }
        campaignGuard.assertOpen(post.getCampaignId());
        return batchTransactions.requiresNewResult(
                () -> confirmPublishAtomically(callerUserId, kocId, postId, command));
    }

    /**
     * Job đăng YouTube chạy nền (không có JWT người dùng) ghi link bài đã lên kênh. Không kiểm trạng thái
     * campaign: yêu cầu đăng đã qua kiểm khi KOC bấm đăng / thử lại; campaign-service tự quyết có tính bài hay không.
     */
    @Override
    public ConfirmPublishResult confirmPublishFromJob(UUID callerUserId, UUID postId, ConfirmPublishCommand command) {
        UUID kocId = kocResolve.resolveKocId(callerUserId);
        return batchTransactions.requiresNewResult(
                () -> confirmPublishAtomically(callerUserId, kocId, postId, command));
    }

    private ConfirmPublishResult confirmPublishAtomically(UUID callerUserId, UUID kocId, UUID postId,
                                                          ConfirmPublishCommand command) {
        PublishedPost post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new PostNotFoundException("Không tìm thấy post " + postId));
        if (!kocId.equals(post.getKocId())) {
            throw new PostNotFoundException("Không tìm thấy post " + postId);
        }
        // BIZ-12 — KOC phải joined campaign.
        if (!agreements.existsJoined(post.getCampaignId(), kocId)) {
            throw new OperationNotPermittedException(
                    "BIZ-12: KOC chưa xác nhận điều khoản campaign, không thể confirm publish");
        }
        // BIZ-5 — 1 URL MXH chỉ được claim bởi 1 post (khớp với unique index).
        PlatformCapabilityPort.Capability capability = capability(post.getPlatform(),
                platformCapabilities.getCapabilities());
        requireEnabled(post.getPlatform(), java.util.Map.of(post.getPlatform(), capability));
        String canonicalUrl;
        String externalPostId;
        if (capability.verificationSupported()) {
            SocialPostUrlParser.ParsedPostUrl parsed =
                    parseForVerification(post.getPlatform(), command.postUrl());
            canonicalUrl = parsed.canonicalUrl();
            externalPostId = parsed.externalPostId();
        } else {
            SsrfValidator.validate(command.postUrl());
            canonicalUrl = command.postUrl().trim();
            externalPostId = null;
        }
        if (post.getStatus() != PostStatus.VERIFIED) throw new ConflictException("Chỉ xác nhận bài đăng đã VERIFIED");
        if (post.getPostUrl() != null && !post.getPostUrl().isBlank()) {
            if (!canonicalUrl.equals(post.getPostUrl())) throw new ConflictException("Bài đăng đã được xác nhận bằng URL khác");
            String product = post.getObligationId() == null ? null : obligations.findById(post.getObligationId())
                    .map(this::productUrl).orElse(null);
            return new ConfirmPublishResult(post, product);
        }
        boolean duplicate = capability.verificationSupported()
                ? posts.existsByPlatformAndExternalPostIdAndIdNot(post.getPlatform(), externalPostId, post.getId())
                : posts.existsByPlatformAndPostUrlAndIdNot(post.getPlatform(), canonicalUrl, post.getId());
        if (duplicate) {
            throw new OwnershipVerificationException(
                    PermanentFailureReason.DUPLICATE_EXTERNAL_POST,
                    "URL này đã được xác nhận đăng bài bởi post khác — mỗi URL chỉ dùng cho 1 post");
        }
        // A5 — gate obligation: còn OPEN + trước deadline trước khi ghi bài.
        // BIZ-5 — kèm productUrl (link TikTok Shop) từ shipment qua obligation.
        if (capability.verificationSupported()) verifyOwnership(post, externalPostId);
        String productUrl = null;
        boolean recoveredObligationCredit = false;
        boolean additionalTaskPost = false;
        if (post.getObligationId() != null) {
            com.influencer.content.core.domain.model.PublishingObligation obligation = obligations
                    .findByIdForUpdate(post.getObligationId())
                    .orElseThrow(() -> new PostNotFoundException(
                            "Không tìm thấy obligation " + post.getObligationId()));
            // Cross-posting the same approved deliverable must not consume another
            // required post or fail merely because its first platform fulfilled it.
            boolean alreadyCounted = java.util.Arrays.stream(PlatformType.values())
                    .filter(platform -> platform != post.getPlatform())
                    .map(platform -> posts.findByDraftIdAndPlatform(post.getDraftId(), platform))
                    .flatMap(java.util.Optional::stream)
                    .anyMatch(other -> obligation.getId().equals(other.getObligationId())
                            && other.getPostUrl() != null && !other.getPostUrl().isBlank());
            boolean reusable = alreadyCounted && (obligation.getStatus()
                    == com.influencer.content.core.domain.model.ObligationStatus.OPEN
                    || obligation.getStatus() == com.influencer.content.core.domain.model.ObligationStatus.FULFILLED);
            productUrl = productUrl(obligation);
            additionalTaskPost = !reusable && canRecordAdditionalTaskPost(post, obligation);
            // Old no-shipment confirmations saved the counter before findById(null)
            // failed. Reuse only a demonstrable orphan credit, without reopening an
            // obligation, increasing its counter or extending its deadline.
            if (!reusable && !additionalTaskPost && obligation.getShipmentId() == null && obligation.getVerifiedPostCount() > 0
                    && obligation.getVerifiedPostCount() <= obligation.getRequiredPosts()
                    && obligation.getStatus() != com.influencer.content.core.domain.model.ObligationStatus.BREACHED
                    && !clock.instant().isAfter(obligation.getDeadline())) {
                long confirmedDrafts = posts.findByCampaignIdAndKocId(post.getCampaignId(), post.getKocId()).stream()
                        .filter(other -> obligation.getId().equals(other.getObligationId()))
                        .filter(other -> other.getPostUrl() != null && !other.getPostUrl().isBlank())
                        .map(PublishedPost::getDraftId).distinct().count();
                recoveredObligationCredit = confirmedDrafts < obligation.getVerifiedPostCount();
            }
            if (!reusable && !recoveredObligationCredit && !additionalTaskPost) {
                obligation.confirmPost(clock.instant());
                obligations.save(obligation);
            }
        }
        post.confirmPublish(canonicalUrl, externalPostId, clock.instant());
        PublishedPost saved = posts.save(post);
        drafts.findById(saved.getDraftId()).ifPresent(publishedDraft -> {
            publishedDraft.scheduleVideoDeletion(saved.getPublishedAt().plus(videoPublishedRetention),
                    com.influencer.content.core.domain.model.VideoRetentionReason.POST_PUBLISHED);
            drafts.save(publishedDraft);
        });
        auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                ContentAuditLog.ENTITY_POST, saved.getId(),
                ContentAuditEventType.POST_CONFIRMED, null, "CONFIRMED",
                callerUserId,
                ContentAuditLog.json("platform", saved.getPlatform(), "recoveredObligationCredit", recoveredObligationCredit,
                        "additionalTaskPost", additionalTaskPost),
                clock.instant()));
        if (!capability.verificationSupported()) {
            appendVerificationAudit(saved, ContentAuditEventType.POST_VERIFICATION_SKIPPED,
                    PostStatus.VERIFIED.name(), "VERIFICATION_NOT_SUPPORTED", callerUserId);
        }
        // ghi OBLIGATION_FULFILLED nếu nghĩa vụ được đáp ứng
        if (productUrl != null && post.getObligationId() != null) {
            com.influencer.content.core.domain.model.PublishingObligation obligation = obligations
                    .findById(post.getObligationId()).orElse(null);
            if (obligation != null && obligation.getStatus()
                    == com.influencer.content.core.domain.model.ObligationStatus.FULFILLED) {
                auditLog.append(ContentAuditLog.append(saved.getBusinessId(), saved.getKocId(),
                        ContentAuditLog.ENTITY_OBLIGATION, post.getObligationId(),
                        ContentAuditEventType.OBLIGATION_FULFILLED,
                        com.influencer.content.core.domain.model.ObligationStatus.OPEN.name(),
                        com.influencer.content.core.domain.model.ObligationStatus.FULFILLED.name(),
                        callerUserId, null, clock.instant()));
            }
        }
        return new ConfirmPublishResult(saved, productUrl);
    }

    private boolean canRecordAdditionalTaskPost(PublishedPost post,
            com.influencer.content.core.domain.model.PublishingObligation obligation) {
        if (obligation.getStatus() != com.influencer.content.core.domain.model.ObligationStatus.FULFILLED
                || clock.instant().isAfter(obligation.getDeadline())) {
            return false;
        }
        UUID taskId = drafts.findById(post.getDraftId())
                .filter(draft -> draft.getStatus() == DraftStatus.APPROVED)
                .map(ContentDraft::getTaskId)
                .orElse(null);
        if (taskId == null) return false;

        // The obligation is a minimum. Extra approved tasks keep their links without adding obligation credit.
        var confirmedTasks = posts.findByCampaignIdAndKocId(post.getCampaignId(), post.getKocId()).stream()
                .filter(other -> obligation.getId().equals(other.getObligationId()))
                .filter(other -> other.getPostUrl() != null && !other.getPostUrl().isBlank())
                .map(PublishedPost::getDraftId)
                .distinct()
                .map(drafts::findById)
                .flatMap(java.util.Optional::stream)
                .map(ContentDraft::getTaskId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        return confirmedTasks.size() >= obligation.getRequiredPosts() && !confirmedTasks.contains(taskId);
    }

    private String productUrl(com.influencer.content.core.domain.model.PublishingObligation obligation) {
        return obligation.getShipmentId() == null ? null : shipments.findById(obligation.getShipmentId())
                .map(com.influencer.content.core.domain.model.SampleShipment::getProductUrl).orElse(null);
    }

    @Override
    public List<ComplianceCheck> runComplianceCheck(UUID postId, List<CheckCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            throw new BadRequestException("Phải có ít nhất 1 rule check");
        }
        PublishedPost post = requirePost(postId);
        Instant now = clock.instant();
        List<ComplianceCheck> rows = commands.stream()
                .map(cmd -> ComplianceCheck.create(postId, cmd.ruleType(), cmd.result(),
                        cmd.flagReason(), now))
                .toList();
        boolean allPass = rows.stream().allMatch(c -> c.getResult() == CheckResult.PASS);
        post.markChecked(allPass ? PostStatus.VERIFIED : PostStatus.INVALID);
        posts.save(post);
        auditLog.append(ContentAuditLog.append(post.getBusinessId(), post.getKocId(),
                ContentAuditLog.ENTITY_POST, post.getId(),
                ContentAuditEventType.POST_COMPLIANCE_CHECKED,
                PostStatus.PENDING_CHECK.name(),
                allPass ? PostStatus.VERIFIED.name() : PostStatus.INVALID.name(),
                null,
                ContentAuditLog.json("rules", commands.size(), "allPass", allPass),
                clock.instant()));
        return checks.saveAll(rows);
    }

    @Override
    public ComplianceFlagResolution resolveFlag(UUID postId, ComplianceRuleType ruleType,
                                                  UUID moderatorId, FlagResolution resolution,
                                                  String reason) {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(ruleType, "ruleType");
        Objects.requireNonNull(moderatorId, "moderatorId");
        Objects.requireNonNull(resolution, "resolution");
        Instant now = clock.instant();

        ComplianceFlagResolution saved = flagResolutions.save(
                ComplianceFlagResolution.create(postId, ruleType, moderatorId, resolution, reason, now));

        ComplianceCheck latestFail = checks.findLatestFail(postId, ruleType).orElse(null);

        boolean currentlyHasOpenFlag = latestFail != null
                && (saved.getResolvedAt() == null || saved.getResolvedAt().isBefore(latestFail.getCheckedAt()));

        if (resolution == FlagResolution.UPHELD) {
            PublishedPost post = requirePost(postId);
            post.markChecked(PostStatus.INVALID);
            posts.save(post);
        } else if (resolution == FlagResolution.OVERRULED) {
            if (!currentlyHasOpenFlag) {
                boolean anyOpenFlag = checks.findByPostId(postId).stream()
                        .filter(c -> c.getResult() == CheckResult.FAIL)
                        .anyMatch(c -> {
                            ComplianceFlagResolution latest = flagResolutions
                                    .findLatest(postId, c.getRuleType()).orElse(null);
                            return latest == null || latest.getResolvedAt().isBefore(c.getCheckedAt());
                        });
                if (!anyOpenFlag) {
                    PublishedPost post = requirePost(postId);
                    post.markChecked(PostStatus.VERIFIED);
                    posts.save(post);
                }
            }
        }

        auditLog.append(ContentAuditLog.append(null, null,
                ContentAuditLog.ENTITY_POST, postId,
                ContentAuditEventType.POST_FLAG_RESOLVED,
                null,
                resolution.name(),
                moderatorId,
                ContentAuditLog.json("ruleType", ruleType, "reason", reason),
                clock.instant()));
        return saved;
    }

    @Override
    public List<PublishedPost> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId) {
        return list(businessId, callerUserId, isKoc, campaignId, null);
    }

    @Override
    public List<PublishedPost> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId,
                                    UUID taskId) {
        java.util.Set<UUID> taskDraftIds = taskId == null ? null
                : drafts.findByTaskId(taskId).stream()
                        .map(com.influencer.content.core.domain.model.ContentDraft::getId)
                        .collect(java.util.stream.Collectors.toSet());
        // SEC-1 — lọc theo chủ sở hữu ngay ở SQL (koc_id / business_id).
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            List<PublishedPost> source = campaignId == null
                    ? posts.findByKocId(kocId)
                    : posts.findByCampaignId(campaignId);
            return source.stream()
                    .filter(post -> kocId.equals(post.getKocId()))
                    .filter(post -> taskDraftIds == null || taskDraftIds.contains(post.getDraftId()))
                    .sorted(Comparator.comparing(PublishedPost::getPublishedAt).reversed())
                    .toList();
        }
        List<PublishedPost> source;
        if (businessId == null) {
            source = campaignId == null ? posts.findAll() : posts.findByCampaignId(campaignId);
        } else {
            source = campaignId == null
                    ? posts.findByBusinessId(businessId)
                    : posts.findByBusinessIdAndCampaignId(businessId, campaignId);
        }
        return source.stream()
                .filter(post -> businessId == null || businessId.equals(post.getBusinessId()))
                .filter(post -> taskDraftIds == null || taskDraftIds.contains(post.getDraftId()))
                .sorted(Comparator.comparing(PublishedPost::getPublishedAt).reversed())
                .toList();
    }

    @Override
    public PublishedPost getById(UUID businessId, UUID callerUserId, boolean isKoc, UUID postId) {
        PublishedPost post = requirePost(postId);
        if (isKoc) {
            UUID kocId = kocResolve.resolveKocId(callerUserId);
            if (!kocId.equals(post.getKocId())) {
                throw new PostNotFoundException("Không tìm thấy post " + postId);
            }
            return post;
        }
        if (businessId != null && !businessId.equals(post.getBusinessId())) {
            throw new PostNotFoundException("Không tìm thấy post " + postId);
        }
        return post;
    }

    @Override
    public List<ComplianceCheck> checksOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                          UUID postId) {
        getById(businessId, callerUserId, isKoc, postId);
        return checks.findByPostId(postId);
    }

    /**
     * BIZ-5 (multi-platform) — final-verify sau chiến dịch: re-verify từng post
     * VERIFIED của campaign qua API platform (bài còn tồn tại) + tiêu đề /
     * description mention sản phẩm ({@code keyword}). URL không parse được
     * theo platform → skipped.
     *
     * <p>R9: KOC unlink platform / không có OAuth →
     * {@link SocialVerificationUnavailableException} → đánh FAIL (INVALID).
     * {@code TOKEN_EXPIRED_NO_REFRESH} là lỗi tạm thời → giữ VERIFIED, retry sau.
     * Không bỏ qua unlink để KOC tránh kiểm tra.</p>
     */
    @Override
    public java.util.List<com.influencer.content.core.domain.model.PostPerformanceSnapshot>
    performanceOf(UUID businessId, UUID callerUserId, boolean isKoc, UUID postId) {
        getById(businessId, callerUserId, isKoc, postId);
        return performance.findByPostId(postId);
    }

    /**
     * BIZ-5 (multi-platform) — final-verify sau chiến dịch: re-verify từng post
     * qua koc-service OAuth: bài phải còn tồn tại ({@code exists}) + title/
     * description/hashtag mention {@code keyword}.
     *
     * <p><b>Chống gian lận hiệu suất:</b> nếu {@code minEngagementRate} được truyền
     * và API trả stats → tính {@code (like+comment+share)/view*100}; dưới ngưỡng
     * bài vẫn VERIFIED + finalVerifiedAt — KPI chỉ là đầu vào tính tiền
     * {@code post_performance_snapshots} (append-only); kết quả báo koc-service
     * cập nhật {@code reputation_score} (lỗi koc chỉ log, không chặn).</p>
     *
     * <p>R9: bài bị xoá / sai chủ / unlink / URL hỏng / không nhắc từ khoá →
     * INVALID + {@code verification_failure_reason}. Lỗi tạm thời (outage,
     * {@code TOKEN_EXPIRED_NO_REFRESH}) → giữ VERIFIED, không set reason,
     * chờ lần chạy sau.</p>
     */
    @Override
    public FinalVerifyResult finalVerifyCampaign(UUID businessId, UUID campaignId, String keyword,
                                                 java.math.BigDecimal minEngagementRate) {
        if (campaignId == null) {
            throw new BadRequestException("campaignId là bắt buộc cho final-verify");
        }
        if (minEngagementRate != null
                && (minEngagementRate.signum() < 0
                || minEngagementRate.compareTo(java.math.BigDecimal.valueOf(100)) > 0)) {
            throw new BadRequestException("minEngagementRate phải trong khoảng 0..100 (%),"
                    + " null = bỏ qua check hiệu suất");
        }
        List<PublishedPost> candidates = posts.findByCampaignId(campaignId).stream()
                .filter(post -> businessId == null || businessId.equals(post.getBusinessId()))
                .filter(post -> post.getStatus() == PostStatus.VERIFIED)
                .filter(post -> post.getPostUrl() != null && !post.getPostUrl().isBlank())
                .filter(post -> post.getKocId() != null)
                .toList();
        java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities;
        try {
            capabilities = platformCapabilities.getCapabilities();
        } catch (RuntimeException unavailable) {
            candidates.forEach(post -> appendVerificationAudit(post,
                    ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE, PostStatus.VERIFIED.name(),
                    "PLATFORM_CATALOG_UNAVAILABLE", businessId));
            return new FinalVerifyResult(0, 0, 0, candidates.size());
        }
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        int checked = 0;
        int passed = 0;
        int failed = 0;
        int skipped = 0;
        for (PublishedPost post : candidates) {
            PlatformCapabilityPort.Capability capability = capabilities.get(post.getPlatform());
            if (capability == null) {
                appendVerificationAudit(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                        PostStatus.VERIFIED.name(), "PLATFORM_CAPABILITY_MISSING", businessId);
                skipped++;
                continue;
            }
            if (!capability.enabled() || !capability.verificationSupported()) {
                appendVerificationAudit(post, ContentAuditEventType.POST_VERIFICATION_SKIPPED,
                        PostStatus.VERIFIED.name(), capability.enabled()
                                ? "VERIFICATION_NOT_SUPPORTED" : "PLATFORM_DISABLED", businessId);
                skipped++;
                continue;
            }
            String postId;
            try {
                postId = parseForVerification(post.getPlatform(), post.getPostUrl())
                        .externalPostId();
            } catch (OwnershipVerificationException e) {
                markFailed(post, e.getReason(), ContentAuditEventType.POST_FINAL_INVALID, businessId);
                checked++;
                failed++;
                continue;
            } catch (BadRequestException e) {
                // URL hỏng/định dạng platform đổi — không phải POST_NOT_FOUND.
                markFailed(post, PermanentFailureReason.URL_NOT_PARSEABLE,
                        ContentAuditEventType.POST_FINAL_INVALID, businessId);
                checked++;
                failed++;
                continue;
            } catch (VerificationTemporarilyUnavailableException e) {
                markTransient(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                        "PLATFORM_CONFIGURATION_UNAVAILABLE", businessId);
                skipped++;
                continue;
            }
            try {
                rateLimiter.acquire(post.getPlatform());
                PlatformVideoQueryPort.VideoInfo info =
                        videoQueries.get(post.getPlatform()).fetchVideoInfo(post.getKocId(), postId);
                boolean exists = info.exists();
                boolean mentions = kw.isEmpty() || containsKeyword(info, kw);
                java.math.BigDecimal rate =
                        com.influencer.content.core.domain.model.PostPerformanceSnapshot
                                .engagementRateOf(info.viewCount(), info.likeCount(),
                                        info.commentCount(), info.shareCount());
                boolean engagementOk = !exists || !mentions || minEngagementRate == null
                        || rate == null || rate.compareTo(minEngagementRate) >= 0;
                boolean ok = exists && mentions && engagementOk;
                // Snapshot hiệu suất (kể cả khi video không tồn tại — làm bằng chứng).
                performance.save(com.influencer.content.core.domain.model.PostPerformanceSnapshot
                        .create(post.getId(), post.getKocId(), post.getCampaignId(),
                                info.viewCount(), info.likeCount(), info.commentCount(),
                                info.shareCount(), ok, clock.instant()));
                String auditReason;
                if (!exists) {
                    auditReason = "VIDEO_NOT_FOUND";
                    post.markVerificationFailed(PermanentFailureReason.POST_NOT_FOUND,
                            clock.instant());
                } else if (!mentions) {
                    // Bài còn tồn tại nhưng không nhắc sản phẩm → vàng giả → INVALID (BR-4.3).
                    auditReason = "KEYWORD_MISMATCH";
                    post.markVerificationFailed(PermanentFailureReason.KEYWORD_MISMATCH,
                            clock.instant());
                } else {
                    // Đạt xác minh. Engagement dưới ngưỡng KHÔNG INVALID — KPI chỉ là
                    // đầu vào tính tiền (PostPerformanceSnapshot.kpiMet), bài vẫn hợp lệ.
                    auditReason = engagementOk ? null : "ENGAGEMENT_BELOW_THRESHOLD";
                    post.markFinalVerified(clock.instant());
                }
                posts.save(post);
                checked++;
                boolean verifyOk = exists && mentions;
                if (verifyOk) {
                    passed++;
                } else {
                    failed++;
                }
                auditLog.append(ContentAuditLog.append(post.getBusinessId(), post.getKocId(),
                        ContentAuditLog.ENTITY_POST, post.getId(),
                        verifyOk ? ContentAuditEventType.POST_FINAL_VERIFIED
                                : ContentAuditEventType.POST_FINAL_INVALID,
                        PostStatus.VERIFIED.name(),
                        verifyOk ? PostStatus.VERIFIED.name() : PostStatus.INVALID.name(),
                        businessId,
                        ContentAuditLog.json("platform", post.getPlatform(),
                                "reason", auditReason,
                                "views", info.viewCount(), "likes", info.likeCount(),
                                "comments", info.commentCount(), "shares", info.shareCount(),
                                "engagementRate", rate == null ? null : rate.toPlainString(),
                                "minEngagementRate", minEngagementRate == null
                                        ? null : minEngagementRate.toPlainString()),
                        clock.instant()));
                // Reputation — koc-service lỗi chỉ log, không chặn final-verify.
                reputation.updateReputation(post.getKocId(), rate, ok);
            } catch (SocialVerificationUnavailableException e) {
                if (isTransientSocialFailure(e)) {
                    // TOKEN_EXPIRED_NO_REFRESH — KOC liên kết lại là sửa được, không INVALID.
                    post.markVerificationUnavailable(clock.instant());
                    posts.save(post);
                    appendVerificationAudit(post,
                            ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                            PostStatus.VERIFIED.name(), e.getMessage(), businessId);
                    checked++;
                    skipped++;
                } else {
                    // NO_* / ACCOUNT_UNLINKED — lỗi xác định theo R9.
                    markFailed(post, PermanentFailureReason.ACCOUNT_UNLINKED,
                            ContentAuditEventType.POST_FINAL_INVALID, businessId);
                    reputation.updateReputation(post.getKocId(), null, false);
                    failed++;
                    checked++;
                }
            } catch (RuntimeException e) {
                markTransient(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                        "UPSTREAM_UNAVAILABLE", businessId);
                skipped++;
            }
        }
        return new FinalVerifyResult(checked, passed, failed, skipped);
    }

    /** Keyword match trong title, description hoặc bất kỳ hashtag nào (không phân biệt hoa thường). */
    @Override
    public int reverifyPublishedPosts(int batchSize) {
        if (batchSize < 1) {
            throw new BadRequestException("batchSize phải lớn hơn 0");
        }
        java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities;
        try {
            capabilities = platformCapabilities.getCapabilities();
        } catch (RuntimeException unavailable) {
            auditAllCandidatePages(batchSize, true, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                    "PLATFORM_CATALOG_UNAVAILABLE");
            return 0;
        }
        int processed = 0;
        UUID lastId = null;
        while (true) {
            List<PublishedPost> candidates = posts.findCandidatesForReverify(lastId, batchSize);
            if (candidates.isEmpty()) break;
            lastId = candidates.get(candidates.size() - 1).getId();
            int[] pageProcessed = {0};
            batchTransactions.requiresNew(() -> {
                for (PublishedPost post : candidates) {
                PlatformCapabilityPort.Capability capability = capabilities.get(post.getPlatform());
                if (capability == null) {
                    appendVerificationAudit(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                            PostStatus.VERIFIED.name(), "PLATFORM_CAPABILITY_MISSING", null);
                    continue;
                }
                if (!capability.enabled() || !capability.verificationSupported()) {
                    appendVerificationAudit(post, ContentAuditEventType.POST_VERIFICATION_SKIPPED,
                            PostStatus.VERIFIED.name(), capability.enabled()
                                    ? "VERIFICATION_NOT_SUPPORTED" : "PLATFORM_DISABLED", null);
                    pageProcessed[0]++;
                    continue;
                }
                try {
                    SocialPostUrlParser.ParsedPostUrl parsed =
                            parseForVerification(post.getPlatform(), post.getPostUrl());
                    if (posts.existsByPlatformAndExternalPostIdAndIdNot(
                            post.getPlatform(), parsed.externalPostId(), post.getId())) {
                        markFailed(post, PermanentFailureReason.DUPLICATE_EXTERNAL_POST,
                                ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                    } else {
                        verifyOwnership(post, parsed.externalPostId());
                        post.markReverified(parsed.externalPostId(), clock.instant());
                        posts.save(post);
                        appendVerificationAudit(post, ContentAuditEventType.POST_REVERIFIED,
                                PostStatus.VERIFIED.name(), null, null);
                    }
                    pageProcessed[0]++;
                } catch (OwnershipVerificationException e) {
                    markFailed(post, e.getReason(), ContentAuditEventType.POST_VERIFICATION_INVALID,
                            null);
                    pageProcessed[0]++;
                } catch (BadRequestException e) {
                    markFailed(post, PermanentFailureReason.URL_NOT_PARSEABLE,
                            ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                    pageProcessed[0]++;
                } catch (VerificationTemporarilyUnavailableException e) {
                    markTransient(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                            "API_UNAVAILABLE", null);
                } catch (RuntimeException e) {
                    markTransient(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                            "API_UNAVAILABLE", null);
                }
                }
            });
            processed += pageProcessed[0];
            if (candidates.size() < batchSize) break;
        }
        return processed;
    }

    @Override
    public int collectDailyPerformance(int batchSize) {
        if (batchSize < 1) throw new BadRequestException("batchSize phải lớn hơn 0");
        java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities;
        try {
            capabilities = platformCapabilities.getCapabilities();
        } catch (RuntimeException unavailable) {
            auditAllCandidatePages(batchSize, false, ContentAuditEventType.DAILY_SNAPSHOT_UNAVAILABLE,
                    "PLATFORM_CATALOG_UNAVAILABLE");
            return 0;
        }
        int saved = 0;
        Instant anomalyEligibleBefore = clock.instant().minus(anomalyMinimumPostAge);
        UUID lastId = null;
        while (true) {
            List<PublishedPost> candidates =
                    posts.findCandidatesForDailyPerformance(lastId, batchSize);
            if (candidates.isEmpty()) break;
            lastId = candidates.get(candidates.size() - 1).getId();
            int[] pageSaved = {0};
            batchTransactions.requiresNew(() -> {
                for (PublishedPost post : candidates) {
                PlatformCapabilityPort.Capability capability = capabilities.get(post.getPlatform());
                if (capability == null || !capability.enabled() || !capability.verificationSupported()) {
                    appendVerificationAudit(post, capability == null
                                    ? ContentAuditEventType.DAILY_SNAPSHOT_UNAVAILABLE
                                    : ContentAuditEventType.POST_VERIFICATION_SKIPPED,
                            PostStatus.VERIFIED.name(), capability == null ? "PLATFORM_CAPABILITY_MISSING"
                                    : capability.enabled() ? "VERIFICATION_NOT_SUPPORTED" : "PLATFORM_DISABLED", null);
                    continue;
                }
                try {
                String externalId = post.getExternalPostId() != null ? post.getExternalPostId()
                        : parseForVerification(post.getPlatform(), post.getPostUrl()).externalPostId();
                PlatformVideoQueryPort verifier = videoQueries.get(post.getPlatform());
                if (verifier == null) throw new IllegalStateException("PLATFORM_ADAPTER_MISSING");
                rateLimiter.acquire(post.getPlatform());
                PlatformVideoQueryPort.VideoInfo info = verifier
                        .fetchVideoInfo(post.getKocId(), externalId);
                if (!info.exists()) {
                    markFailed(post, PermanentFailureReason.POST_NOT_FOUND,
                            ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                    continue;
                }
                boolean oldEnoughForAnomaly = post.getPublishedAt() != null
                        && !post.getPublishedAt().isAfter(anomalyEligibleBefore);
                var baseline = oldEnoughForAnomaly
                        ? performance.findDailyBaseline(post.getKocId(), post.getPlatform(),
                                post.getId(), anomalyEligibleBefore)
                        : List.<com.influencer.content.core.domain.model.PostPerformanceSnapshot>of();
                java.math.BigDecimal lr = com.influencer.content.core.domain.model.PostPerformanceSnapshot.rateOf(info.viewCount(), info.likeCount());
                java.math.BigDecimal cr = com.influencer.content.core.domain.model.PostPerformanceSnapshot.rateOf(info.viewCount(), info.commentCount());
                java.math.BigDecimal sr = com.influencer.content.core.domain.model.PostPerformanceSnapshot.rateOf(info.viewCount(), info.shareCount());
                List<String> reasons = new java.util.ArrayList<>();
                if (isAnomaly(lr, baseline.stream().map(com.influencer.content.core.domain.model.PostPerformanceSnapshot::getLikeRate).toList())) reasons.add("LIKE_RATE_GT_3X_MEDIAN");
                if (isAnomaly(cr, baseline.stream().map(com.influencer.content.core.domain.model.PostPerformanceSnapshot::getCommentRate).toList())) reasons.add("COMMENT_RATE_GT_3X_MEDIAN");
                if (isAnomaly(sr, baseline.stream().map(com.influencer.content.core.domain.model.PostPerformanceSnapshot::getShareRate).toList())) reasons.add("SHARE_RATE_GT_3X_MEDIAN");
                var anomaly = reasons.isEmpty()
                        ? com.influencer.content.core.domain.model.PostPerformanceSnapshot.AnomalyStatus.NORMAL
                        : com.influencer.content.core.domain.model.PostPerformanceSnapshot.AnomalyStatus.REVIEW;
                performance.save(com.influencer.content.core.domain.model.PostPerformanceSnapshot.createDaily(
                        post.getId(), post.getKocId(), post.getCampaignId(), info.viewCount(), info.likeCount(),
                        info.commentCount(), info.shareCount(), anomaly, String.join(",", reasons), clock.instant()));
                captions.upsert(post.getId(), post.getKocId(), info.title(), info.description(),
                        info.hashtags(), clock.instant());
                pageSaved[0]++;
                } catch (SocialVerificationUnavailableException unavailable) {
                    if (isTransientSocialFailure(unavailable)) {
                        // TOKEN_EXPIRED_NO_REFRESH — không đổi trạng thái bài, chỉ ghi audit.
                        auditLog.append(ContentAuditLog.append(post.getBusinessId(),
                                post.getKocId(), ContentAuditLog.ENTITY_POST, post.getId(),
                                ContentAuditEventType.DAILY_SNAPSHOT_UNAVAILABLE, null, null, null,
                                ContentAuditLog.json("reason", unavailable.getMessage()),
                                clock.instant()));
                    } else {
                        markFailed(post, PermanentFailureReason.ACCOUNT_UNLINKED,
                                ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                    }
                } catch (RuntimeException unavailable) {
                    auditLog.append(ContentAuditLog.append(post.getBusinessId(), post.getKocId(),
                            ContentAuditLog.ENTITY_POST, post.getId(), ContentAuditEventType.DAILY_SNAPSHOT_UNAVAILABLE,
                            null, null, null, ContentAuditLog.json("reason", "API_UNAVAILABLE"), clock.instant()));
                }
                }
            });
            saved += pageSaved[0];
            if (candidates.size() < batchSize) break;
        }
        return saved;
    }

    @Override
    public PayoutVerificationResult verifyForPayout(UUID campaignId, UUID kocId) {
        if (campaignId == null || kocId == null) {
            throw new BadRequestException("campaignId và kocId là bắt buộc để xác minh chi tiền");
        }
        List<PublishedPost> candidates = posts.findPayoutCandidates(campaignId, kocId);
        if (candidates.isEmpty()) {
            return new PayoutVerificationResult(false, "NO_ELIGIBLE_POSTS", null);
        }
        java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities;
        try {
            capabilities = platformCapabilities.getCapabilities();
        } catch (RuntimeException unavailable) {
            return new PayoutVerificationResult(false, "API_UNAVAILABLE", null);
        }
        for (PublishedPost post : candidates) {
            PlatformCapabilityPort.Capability capability = capabilities.get(post.getPlatform());
            if (capability == null || !capability.enabled() || !capability.verificationSupported()) {
                return new PayoutVerificationResult(false, "VERIFICATION_NOT_SUPPORTED", post.getId());
            }
            try {
                String externalId = post.getExternalPostId() != null
                        ? post.getExternalPostId()
                        : parseForVerification(post.getPlatform(), post.getPostUrl()).externalPostId();
                PlatformVideoQueryPort.VideoInfo info = verifyOwnership(post, externalId);
                if (!info.exists()) {
                    markFailed(post, PermanentFailureReason.POST_NOT_FOUND,
                            ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                    return new PayoutVerificationResult(false, "POST_NOT_FOUND", post.getId());
                }
            } catch (OwnershipVerificationException e) {
                markFailed(post, e.getReason(), ContentAuditEventType.POST_VERIFICATION_INVALID,
                        null);
                return new PayoutVerificationResult(false, e.getReason().name(), post.getId());
            } catch (BadRequestException e) {
                // URL hỏng/định dạng platform đổi — không phải bài bị xoá.
                markFailed(post, PermanentFailureReason.URL_NOT_PARSEABLE,
                        ContentAuditEventType.POST_VERIFICATION_INVALID, null);
                return new PayoutVerificationResult(false, "URL_NOT_PARSEABLE", post.getId());
            } catch (RuntimeException e) {
                appendVerificationAudit(post, ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE,
                        PostStatus.VERIFIED.name(), "API_UNAVAILABLE", null);
                return new PayoutVerificationResult(false, "API_UNAVAILABLE", post.getId());
            }
        }
        return new PayoutVerificationResult(true, null, null);
    }

    private void auditAllCandidatePages(int batchSize, boolean reverify,
                                        ContentAuditEventType eventType, String reason) {
        UUID lastId = null;
        while (true) {
            List<PublishedPost> page = reverify
                    ? posts.findCandidatesForReverify(lastId, batchSize)
                    : posts.findCandidatesForDailyPerformance(lastId, batchSize);
            if (page.isEmpty()) return;
            batchTransactions.requiresNew(() -> page.forEach(post -> appendVerificationAudit(
                    post, eventType, PostStatus.VERIFIED.name(), reason, null)));
            lastId = page.get(page.size() - 1).getId();
            if (page.size() < batchSize) return;
        }
    }

    static boolean isAnomaly(java.math.BigDecimal current, List<java.math.BigDecimal> values) {
        if (current == null) return false;
        List<java.math.BigDecimal> usable = values.stream().filter(Objects::nonNull).sorted().toList();
        if (usable.size() < 5) return false;
        java.math.BigDecimal median = usable.size() % 2 == 1 ? usable.get(usable.size()/2)
                : usable.get(usable.size()/2-1).add(usable.get(usable.size()/2))
                    .divide(java.math.BigDecimal.valueOf(2));
        return median.signum() > 0 && current.compareTo(median.multiply(java.math.BigDecimal.valueOf(3))) > 0;
    }

    private PlatformVideoQueryPort.VideoInfo verifyOwnership(PublishedPost post, String externalPostId) {
        PlatformVideoQueryPort verifier = videoQueries.get(post.getPlatform());
        if (verifier == null) {
            throw new VerificationTemporarilyUnavailableException(
                    "Thiếu verification adapter cho " + post.getPlatform(), null);
        }
        try {
            rateLimiter.acquire(post.getPlatform());
            PlatformVideoQueryPort.VideoInfo info =
                    verifier.fetchVideoInfo(post.getKocId(), externalPostId);
            if (!info.exists()) {
                throw new OwnershipVerificationException(PermanentFailureReason.POST_NOT_FOUND,
                        "Bài " + post.getPlatform() + " không tồn tại hoặc không thuộc tài khoản KOC đã liên kết");
            }
            return info;
        } catch (SocialVerificationUnavailableException e) {
            if (isTransientSocialFailure(e)) {
                // TOKEN_EXPIRED_NO_REFRESH — lỗi tạm thời, giữ exception để caller
                // phân loại (không wrap thành unlink vĩnh viễn).
                throw e;
            }
            throw new OwnershipVerificationException(PermanentFailureReason.ACCOUNT_UNLINKED,
                    "Tài khoản " + post.getPlatform() + " chưa được liên kết hoặc token không còn hợp lệ");
        } catch (com.influencer.content.core.domain.exception.SocialAccountActionRequiredException
                 | VerificationTemporarilyUnavailableException e) {
            throw e;
        } catch (OwnershipVerificationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new VerificationTemporarilyUnavailableException(
                    "Dịch vụ xác minh " + post.getPlatform() + " tạm thời không khả dụng", e);
        }
    }

    /**
     * R9 — lỗi XÁC ĐỊNH khi xác minh: VERIFIED → INVALID + lý do persist + audit.
     * Dùng cho POST_NOT_FOUND / NOT_OWNED / ACCOUNT_UNLINKED / URL_NOT_PARSEABLE /
     * KEYWORD_MISMATCH / DUPLICATE_EXTERNAL_POST.
     */
    private void markFailed(PublishedPost post, PermanentFailureReason reason,
                            ContentAuditEventType eventType, UUID actorId) {
        post.markVerificationFailed(reason, clock.instant());
        posts.save(post);
        appendVerificationAudit(post, eventType, PostStatus.INVALID.name(), reason.name(), actorId);
    }

    /**
     * R9 — lỗi TẠM THỜI: giữ VERIFIED, chỉ cập nhật lastVerifiedAt + audit
     * (lý do tạm thời không persist vào verification_failure_reason).
     */
    private void markTransient(PublishedPost post, ContentAuditEventType eventType,
                               String reason, UUID actorId) {
        post.markVerificationUnavailable(clock.instant());
        posts.save(post);
        appendVerificationAudit(post, eventType, PostStatus.VERIFIED.name(), reason, actorId);
    }

    /** TOKEN_EXPIRED_NO_REFRESH → tạm thời (KOC liên kết lại được); còn lại vĩnh viễn. */
    private static boolean isTransientSocialFailure(SocialVerificationUnavailableException e) {
        return "TOKEN_EXPIRED_NO_REFRESH".equals(e.getMessage());
    }

    private void appendVerificationAudit(PublishedPost post, ContentAuditEventType eventType,
                                         String statusTo, String reason, UUID actorId) {
        auditLog.append(ContentAuditLog.append(post.getBusinessId(), post.getKocId(),
                ContentAuditLog.ENTITY_POST, post.getId(), eventType,
                PostStatus.VERIFIED.name(), statusTo, actorId,
                ContentAuditLog.json("platform", post.getPlatform(), "reason", reason),
                clock.instant()));
    }

    private static boolean containsKeyword(PlatformVideoQueryPort.VideoInfo info, String kw) {
        String lower = kw.toLowerCase(Locale.ROOT);
        if (info.title() != null && info.title().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        if (info.description() != null && info.description().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        if (info.hashtags() != null) {
            for (String h : info.hashtags()) {
                if (h.toLowerCase(Locale.ROOT).contains(lower)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static PlatformCapabilityPort.Capability capability(PlatformType platform,
            java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities) {
        PlatformCapabilityPort.Capability capability = capabilities.get(platform);
        if (capability == null) throw new VerificationTemporarilyUnavailableException(
                "Thiếu capability cho platform " + platform, null);
        return capability;
    }

    private static void requireEnabled(PlatformType platform,
            java.util.Map<PlatformType, PlatformCapabilityPort.Capability> capabilities) {
        PlatformCapabilityPort.Capability capability = capability(platform, capabilities);
        if (!capability.enabled()) throw new OperationNotPermittedException(
                "Platform đang bị tắt: " + platform);
    }

    private static SocialPostUrlParser.ParsedPostUrl parseForVerification(PlatformType platform, String url) {
        try {
            return SocialPostUrlParser.parse(platform, url);
        } catch (OwnershipVerificationException e) {
            if (e.getReason() == PermanentFailureReason.UNSUPPORTED_PLATFORM) {
                throw new VerificationTemporarilyUnavailableException(
                        "Thiếu URL parser cho platform đã bật verification: " + platform, e);
            }
            throw e;
        }
    }

    /** Bóc id bài theo platform (TikTok /video|photo/\d+; Facebook /posts|videos/\d+; Instagram /p|reel/\w+). */
    private PublishedPost requirePost(UUID postId) {
        return posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Không tìm thấy post " + postId));
    }
}
