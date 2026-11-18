package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.port.in.ManageDraftVideoRetentionUseCase;
import com.influencer.content.core.domain.model.ContentDraft;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/content-drafts")
public class DraftVideoRetentionController {
    private final ManageDraftVideoRetentionUseCase retention;

    public DraftVideoRetentionController(ManageDraftVideoRetentionUseCase retention) {
        this.retention = retention;
    }

    @PutMapping("/{id}/video-retention-hold")
    @PreAuthorize("hasRole('ADMIN')")
    public HoldResponse place(@PathVariable UUID id, @Valid @RequestBody HoldRequest request,
                              @AuthenticationPrincipal Jwt jwt) {
        return HoldResponse.from(retention.placeLegalHold(id, request.holdUntil(), request.reason(),
                TokenRoles.userId(jwt)));
    }

    @DeleteMapping("/{id}/video-retention-hold")
    @PreAuthorize("hasRole('ADMIN')")
    public HoldResponse clear(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return HoldResponse.from(retention.clearLegalHold(id, TokenRoles.userId(jwt)));
    }

    public record HoldRequest(@NotNull @Future Instant holdUntil,
                              @NotBlank @Size(max = 1000) String reason) { }

    public record HoldResponse(UUID draftId, Instant deleteAfter, String retentionReason,
                               Instant holdUntil, String holdReason) {
        static HoldResponse from(ContentDraft draft) {
            return new HoldResponse(draft.getId(), draft.getVideoDeleteAfter(),
                    draft.getVideoRetentionReason() == null ? null : draft.getVideoRetentionReason().name(),
                    draft.getVideoLegalHoldUntil(), draft.getVideoLegalHoldReason());
        }
    }
}
