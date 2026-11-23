package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.ContentDraftResponse;
import com.influencer.content.core.application.port.in.GetTaskViewQuery;
import com.influencer.content.core.application.port.in.GetTaskViewQuery.TaskPage;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.model.ContentDraft;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * F15 — Task View computed (không bảng riêng). Phase 1: KOC GET /mine.
 * Phase 2: Business GET /tasks?campaignId= (TODO).
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final GetTaskViewQuery query;
    private final KocResolvePort kocResolve;
    private final DraftRepositoryPort drafts;

    public TaskController(GetTaskViewQuery query, KocResolvePort kocResolve,
                          DraftRepositoryPort drafts) {
        this.query = query;
        this.kocResolve = kocResolve;
        this.drafts = drafts;
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('KOC', 'ADMIN')")
    public TaskResponse mine(@AuthenticationPrincipal Jwt jwt,
                             @RequestParam(required = false) UUID campaignId,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size) {
        UUID userId = TokenRoles.userId(jwt);
        UUID kocId = kocResolve.resolveKocId(userId);
        TaskPage taskPage = query.listForKoc(kocId, campaignId, page, size);
        return TaskResponse.from(taskPage);
    }

    /** Danh sách draft của một task (các version) — KOC/BUSINESS/ADMIN. */
    @GetMapping("/{taskId}/drafts")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN')")
    public List<ContentDraftResponse> getDraftsByTaskId(@PathVariable UUID taskId,
                                                         @AuthenticationPrincipal Jwt jwt) {
        List<ContentDraft> result = drafts.findByTaskId(taskId);
        if (TokenRoles.isRole(jwt, "koc")) {
            UUID kocId = kocResolve.resolveKocId(TokenRoles.userId(jwt));
            result = result.stream()
                    .filter(d -> kocId.equals(d.getKocId()))
                    .toList();
        } else if (TokenRoles.businessProfileId(jwt) != null) {
            UUID bId = TokenRoles.businessProfileId(jwt);
            result = result.stream()
                    .filter(d -> bId.equals(d.getBusinessId()))
                    .toList();
        }
        return result.stream()
                .sorted(Comparator.comparing(ContentDraft::getSubmittedAt).reversed())
                .map(ContentDraftResponse::from)
                .toList();
    }
}