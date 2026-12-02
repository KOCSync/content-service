package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.ConfirmPublishRequest;
import com.influencer.content.api.web.dto.FinalVerifyRequest;
import com.influencer.content.api.web.dto.FinalVerifyResponse;
import com.influencer.content.api.web.dto.PublishPostRequest;
import com.influencer.content.api.web.dto.PublishedPostDetailResponse;
import com.influencer.content.api.web.dto.PublishedPostResponse;
import com.influencer.content.api.web.dto.PostPerformanceResponse;
import com.influencer.content.api.web.dto.PublishedPostMetricsResponse;
import com.influencer.content.api.web.dto.ResolveFlagRequest;
import com.influencer.content.api.web.dto.RunComplianceCheckRequest;
import com.influencer.content.core.application.port.in.GetCampaignPublishedPostMetricsUseCase;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.in.RefreshPostMetricsUseCase;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PlatformType;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Bai dang MXH + AI compliance.
 * BR-4.1 publish chi voi draft APPROVED; BR-4.3 post INVALID tra KOC sua.
 */
@RestController
@RequestMapping("/api/v1/published-posts")
public class PublishedPostController {

    private final ManagePostUseCase useCase;
    private final ComplianceFlagResolutionRepositoryPort flagResolutions;
    private final RefreshPostMetricsUseCase refreshPostMetrics;
    private final GetCampaignPublishedPostMetricsUseCase campaignMetrics;

    public PublishedPostController(ManagePostUseCase useCase,
                                   ComplianceFlagResolutionRepositoryPort flagResolutions,
                                   RefreshPostMetricsUseCase refreshPostMetrics,
                                   GetCampaignPublishedPostMetricsUseCase campaignMetrics) {
        this.useCase = useCase;
        this.flagResolutions = flagResolutions;
        this.refreshPostMetrics = refreshPostMetrics;
        this.campaignMetrics = campaignMetrics;
    }

    /** KOC tao post cho compliance check (khong postUrl). */
    @PostMapping
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.CREATED)
    public PublishedPostResponse publish(@Valid @RequestBody PublishPostRequest request,
                                         @AuthenticationPrincipal Jwt jwt) {
        return PublishedPostResponse.from(useCase.publish(TokenRoles.userId(jwt),
                new ManagePostUseCase.PublishCommand(
                        request.draftId(),
                        PlatformType.valueOf(request.platform()))));
    }

    /**
     * He thong/AI compliance (BR-4.2/4.4).
     *
     * <p>SEC-1 — chi ADMIN/MODERATOR (da chot xem toan bo post) nen truyen
     * businessId = null vao getById/checksOf: khong loc tenant o day la chu dich,
     * khong phai loi la.</p>
     */
    @PostMapping("/{id}/compliance-checks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public PublishedPostDetailResponse runComplianceCheck(
            @PathVariable UUID id,
            @Valid @RequestBody RunComplianceCheckRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        List<ManagePostUseCase.CheckCommand> commands = request.checks().stream()
                .map(item -> new ManagePostUseCase.CheckCommand(
                        com.influencer.content.core.domain.model.ComplianceRuleType.valueOf(item.ruleType()),
                        com.influencer.content.core.domain.model.CheckResult.valueOf(item.result()),
                        item.flagReason()))
                .toList();
        useCase.runComplianceCheck(id, commands);
        return PublishedPostDetailResponse.from(
                useCase.getById(null, TokenRoles.userId(jwt), false, id),
                useCase.checksOf(null, TokenRoles.userId(jwt), false, id));
    }

    /** Moderator gỡ/giữ cờ vi phạm — trả về post detail kèm resolution. */
    @PostMapping("/{id}/flag-resolutions")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public PublishedPostDetailResponse resolveFlag(@PathVariable UUID id,
                                                    @Valid @RequestBody ResolveFlagRequest request,
                                                    @AuthenticationPrincipal Jwt jwt) {
        useCase.resolveFlag(id,
                ComplianceRuleType.valueOf(request.ruleType()),
                TokenRoles.userId(jwt),
                FlagResolution.valueOf(request.resolution()),
                request.reason());
        PublishedPostDetailResponse detail = PublishedPostDetailResponse.from(
                useCase.getById(null, TokenRoles.userId(jwt), false, id),
                useCase.checksOf(null, TokenRoles.userId(jwt), false, id));
        return detail;
    }

    /** KOC xac nhan da dang len MXH that (chi goi duoc khi post VERIFIED). */
    @PostMapping("/{id}/confirm-publish")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public PublishedPostResponse confirmPublish(@PathVariable UUID id,
                                                 @Valid @RequestBody ConfirmPublishRequest request,
                                                 @AuthenticationPrincipal Jwt jwt) {
        ManagePostUseCase.ConfirmPublishResult result = useCase.confirmPublish(
                TokenRoles.userId(jwt), id,
                new ManagePostUseCase.ConfirmPublishCommand(request.postUrl()));
        return PublishedPostResponse.from(result.post(), result.productUrl());
    }

    /** KOC dang lai post INVALID (khong postUrl — cho check lai). */
    @PutMapping("/{id}/republish")
    @PreAuthorize("hasRole('KOC')")
    public PublishedPostResponse republish(@PathVariable UUID id,
                                            @AuthenticationPrincipal Jwt jwt) {
        return PublishedPostResponse.from(useCase.republish(TokenRoles.userId(jwt), id,
                new ManagePostUseCase.RepublishCommand()));
    }

    /**
     * BIZ-5 — final-verify sau chiến dịch (thường do business/admin gọi khi campaign
     * kết thúc): re-verify post VERIFIED của campaign qua TikTok API — bài còn tồn
     * tại + tiêu đề mention keyword sản phẩm. Fail → INVALID (BR-4.3).
     */
    @PostMapping("/campaigns/{campaignId}/final-verify")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    @ResponseStatus(HttpStatus.OK)
    public FinalVerifyResponse finalVerifyCampaign(
            @PathVariable UUID campaignId,
            @RequestBody(required = false) FinalVerifyRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return FinalVerifyResponse.from(useCase.finalVerifyCampaign(
                CallerBusinessId.of(jwt), campaignId,
                request == null ? null : request.keyword(),
                request == null ? null : request.minEngagementRate()));
    }

    /**
     * Chống gian lận — lịch sử snapshot hiệu suất bài đăng (append-only):
     * view/like/comment/share + engagement rate mỗi lần final-verify.
     */
    @GetMapping("/{id}/performance")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public List<PostPerformanceResponse> performance(@PathVariable UUID id,
                                                     @AuthenticationPrincipal Jwt jwt) {
        return useCase.performanceOf(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), id)
                .stream()
                .map(PostPerformanceResponse::from)
                .toList();
    }

    /**
     * Làm mới số liệu ngay (KOC chủ bài / BUSINESS / ADMIN / MODERATOR).
     * Cooldown 60s/bài; không đổi trạng thái post.
     */
    @PostMapping("/{id}/refresh-metrics")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public PostPerformanceResponse refreshMetrics(@PathVariable UUID id,
                                                  @AuthenticationPrincipal Jwt jwt) {
        return PostPerformanceResponse.from(refreshPostMetrics.refresh(
                TokenRoles.userId(jwt), CallerBusinessId.of(jwt), isKoc(jwt),
                TokenRoles.isRole(jwt, "moderator"), id));
    }

    /**
     * Bảng "Bài đã đăng" của Business ở Campaign Detail: mỗi bài kèm số liệu mới nhất
     * (view/like/comment/share + engagement) đọc trực tiếp từ published_posts,
     * số lượng snapshot + trạng thái bất thường gần nhất + mã/tên KOC.
     */
    @GetMapping("/campaigns/{campaignId}/published-posts-with-metrics")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN', 'MODERATOR')")
    public List<PublishedPostMetricsResponse> campaignPublishedPostsWithMetrics(
            @PathVariable UUID campaignId,
            @AuthenticationPrincipal Jwt jwt) {
        return campaignMetrics.publishedPostMetrics(CallerBusinessId.of(jwt), campaignId)
                .stream()
                .map(PublishedPostMetricsResponse::from)
                .toList();
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public List<PublishedPostResponse> list(@RequestParam(required = false) UUID campaignId,
                                            @RequestParam(required = false) UUID taskId,
                                            @AuthenticationPrincipal Jwt jwt) {
        return useCase.list(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), campaignId, taskId)
                .stream()
                .map(PublishedPostResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public PublishedPostDetailResponse getById(@PathVariable UUID id,
                                               @AuthenticationPrincipal Jwt jwt) {
        return PublishedPostDetailResponse.from(
                useCase.getById(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), id),
                useCase.checksOf(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), id));
    }

    private boolean isKoc(Jwt jwt) {
        return TokenRoles.isRole(jwt, "koc");
    }

}
