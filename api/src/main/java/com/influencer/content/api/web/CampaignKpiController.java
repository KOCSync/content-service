package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.CampaignKpiResponse;
import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** KPI tổng hợp campaign — Business refresh 1 lần/giờ. */
@RestController
@RequestMapping("/api/v1/campaigns/{campaignId}/kpi")
public class CampaignKpiController {

    private static final Duration RATE_HINT = Duration.ofHours(1);

    private final ManageCampaignKpiUseCase kpiUseCase;

    public CampaignKpiController(ManageCampaignKpiUseCase kpiUseCase) {
        this.kpiUseCase = kpiUseCase;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN', 'MODERATOR')")
    public ResponseEntity<CampaignKpiResponse> getKpi(
            @PathVariable UUID campaignId,
            @AuthenticationPrincipal Jwt jwt) {
        UUID businessId = CallerBusinessId.of(jwt);
        CampaignKpiSnapshot kpi = kpiUseCase.getKpi(businessId, campaignId);
        if (kpi == null) {
            return ResponseEntity.noContent().build();
        }
        String nextRefresh = kpi.getCapturedAt().plus(RATE_HINT)
                .atZone(ZoneOffset.ofHours(7)).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return ResponseEntity.ok(CampaignKpiResponse.from(kpi, nextRefresh));
    }

    @PostMapping("/refresh")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public ResponseEntity<CampaignKpiResponse> refreshKpi(
            @PathVariable UUID campaignId,
            @AuthenticationPrincipal Jwt jwt) {
        UUID businessId = CallerBusinessId.of(jwt);
        try {
            CampaignKpiSnapshot kpi = kpiUseCase.refreshKpi(businessId, campaignId);
            if (kpi == null) {
                return ResponseEntity.noContent().build();
            }
            return ResponseEntity.ok(CampaignKpiResponse.from(kpi, null));
        } catch (com.influencer.content.core.domain.exception.OperationNotPermittedException e) {
            CampaignKpiSnapshot existing = kpiUseCase.getKpi(businessId, campaignId);
            String nextRefresh = existing != null
                    ? existing.getCapturedAt().plus(RATE_HINT)
                    .atZone(ZoneOffset.ofHours(7)).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    : null;
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(RATE_HINT.toSeconds()))
                    .body(existing != null ? CampaignKpiResponse.from(existing, nextRefresh) : null);
        }
    }
}