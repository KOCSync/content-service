package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.CampaignSentimentUseCase;
import com.influencer.content.core.application.port.in.CampaignSentimentUseCase.Summary;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/campaigns/{id}/comment-sentiment")
@PreAuthorize("hasRole('BUSINESS')")
public class CampaignSentimentController {
    private final CampaignSentimentUseCase useCase;

    public CampaignSentimentController(CampaignSentimentUseCase useCase) {
        this.useCase = useCase;
    }

    @GetMapping
    public Summary get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return useCase.get(CallerBusinessId.of(jwt), id, false);
    }

    @PostMapping
    public Summary start(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return useCase.get(CallerBusinessId.of(jwt), id, true);
    }
}
