package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.CallerBusinessId;
import com.influencer.content.api.web.dto.AgreementResponse;
import com.influencer.content.api.web.dto.CreateTermRequest;
import com.influencer.content.api.web.dto.TermResponse;
import com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.UUID;
import java.util.List;
import com.influencer.content.api.web.dto.CampaignCouponResponse;

/**
 * BIZ-12 — REST endpoints cho KOC agreement (bảng tạm, độc lập campaign-service).
 */
@RestController
@RequestMapping("/api/v1/campaigns/{campaignId}")
public class CampaignAgreementController {

    private final ManageCampaignAgreementUseCase useCase;

    public CampaignAgreementController(ManageCampaignAgreementUseCase useCase) {
        this.useCase = useCase;
    }

    /** Business tạo terms mới nhất cho campaign. */
    @PostMapping("/terms")
    @PreAuthorize("hasRole('BUSINESS')")
    @ResponseStatus(HttpStatus.CREATED)
    public TermResponse createTerm(@PathVariable UUID campaignId,
                                   @Valid @RequestBody CreateTermRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return TermResponse.from(useCase.createLatestTerm(CallerBusinessId.of(jwt),
                new ManageCampaignAgreementUseCase.ConfirmTermsCommand(
                        campaignId, request.termsVersion(), request.termsContent(),
                        request.requiredPosts(), request.campaignDurationDays())));
    }

    /** KOC xác nhận điều khoản → joined. */
    @PostMapping("/confirm-terms")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public AgreementResponse confirmTerms(@PathVariable UUID campaignId,
                                           @AuthenticationPrincipal Jwt jwt) {
        var result = useCase.confirmTerms(TokenRoles.userId(jwt), campaignId);
        return AgreementResponse.from(result.agreement(), result.coupon());
    }

    @GetMapping("/coupon")
    @PreAuthorize("hasRole('KOC')")
    public CampaignCouponResponse myCoupon(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return CampaignCouponResponse.from(useCase.couponOf(TokenRoles.userId(jwt), campaignId));
    }

    @GetMapping("/coupons")
    @PreAuthorize("hasAnyRole('BUSINESS','ADMIN')")
    public List<CampaignCouponResponse> coupons(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return useCase.listCoupons(CallerBusinessId.of(jwt), campaignId).stream().map(CampaignCouponResponse::from).toList();
    }

    @PostMapping("/coupons/backfill")
    @PreAuthorize("hasRole('BUSINESS')")
    public List<CampaignCouponResponse> backfill(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return useCase.backfillCoupons(CallerBusinessId.of(jwt), campaignId).stream().map(CampaignCouponResponse::from).toList();
    }
}
