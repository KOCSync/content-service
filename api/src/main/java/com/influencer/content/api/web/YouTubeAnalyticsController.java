package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.service.YouTubeAnalyticsService;
import com.influencer.content.core.application.port.out.YouTubeAnalyticsCachePort.Snapshot;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/published-posts/{postId}/youtube-analytics")
@PreAuthorize("hasAnyRole('BUSINESS','KOC','ADMIN','MODERATOR')")
public class YouTubeAnalyticsController {
    private final YouTubeAnalyticsService service;
    public YouTubeAnalyticsController(YouTubeAnalyticsService service) { this.service = service; }
    @GetMapping public Snapshot get(@PathVariable UUID postId, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), TokenRoles.isRole(jwt,"koc"),postId,false);
    }
    @PostMapping("/refresh") public Snapshot refresh(@PathVariable UUID postId, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), TokenRoles.isRole(jwt,"koc"),postId,true);
    }
}
