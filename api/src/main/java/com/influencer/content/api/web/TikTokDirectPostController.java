package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.port.out.TikTokAttemptPort.Attempt;
import com.influencer.content.core.application.port.out.TikTokDirectPostPort.Settings;
import com.influencer.content.core.application.service.TikTokDirectPostService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/content-drafts/{draftId}/tiktok-post")
public class TikTokDirectPostController {
    private final TikTokDirectPostService posts;

    public TikTokDirectPostController(TikTokDirectPostService posts) {
        this.posts = posts;
    }

    public record StartRequest(@NotNull UUID accountId, @NotNull Settings settings,
                               @Min(value = 1, message = "durationSeconds phải >= 1") Integer durationSeconds,
                               UUID retryUncertainAttemptId) {}

    @GetMapping
    @PreAuthorize("hasRole('KOC')")
    public ResponseEntity<Attempt> attempt(@PathVariable UUID draftId, @AuthenticationPrincipal Jwt jwt) {
        return posts.findAttempt(TokenRoles.userId(jwt), draftId)
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasRole('KOC')")
    public Attempt start(@PathVariable UUID draftId, @Valid @RequestBody StartRequest body,
                         @AuthenticationPrincipal Jwt jwt) {
        return posts.start(TokenRoles.userId(jwt), draftId, body.accountId(), body.settings(),
                body.durationSeconds(), body.retryUncertainAttemptId());
    }
}
