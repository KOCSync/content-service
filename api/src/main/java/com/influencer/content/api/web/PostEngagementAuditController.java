package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.PostEngagementAuditResponse;
import com.influencer.content.core.application.port.in.AuditEngagementUseCase;
import com.influencer.content.core.application.service.EngagementRuleAuditService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Đánh giá tương tác ảo (AI, tham khảo) — không đổi trạng thái bài đăng.
 *
 * <ul>
 *   <li>GET: KOC chủ bài / BUSINESS của chiến dịch / ADMIN / MODERATOR.</li>
 *   <li>POST: BUSINESS / ADMIN / MODERATOR (throttle 1 giờ/bài).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/published-posts/{id}/engagement-audit")
public class PostEngagementAuditController {

    private final AuditEngagementUseCase useCase;
    private final EngagementRuleAuditService rules;

    public PostEngagementAuditController(AuditEngagementUseCase useCase, EngagementRuleAuditService rules) {
        this.useCase = useCase;
        this.rules = rules;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public ResponseEntity<PostEngagementAuditResponse> latest(@PathVariable UUID id,
                                                             @AuthenticationPrincipal Jwt jwt) {
        if (!TokenRoles.isRole(jwt, "koc")) {
            var audit = rules.latest(CallerBusinessId.of(jwt), staff(jwt), id);
            if (audit.isPresent()) {
                return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                        .body(PostEngagementAuditResponse.fromRules(audit.get()));
            }
        }
        var view = useCase.latest(TokenRoles.userId(jwt), CallerBusinessId.of(jwt),
                TokenRoles.isRole(jwt, "koc"), TokenRoles.isRole(jwt, "moderator"), id);
        PostEngagementAuditResponse body = PostEngagementAuditResponse.from(view);
        return body == null
                ? ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN', 'MODERATOR')")
    public PostEngagementAuditResponse start(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return PostEngagementAuditResponse.fromRules(rules.start(CallerBusinessId.of(jwt), staff(jwt), id));
    }

    @PostMapping("/{assessmentId}/review")
    @PreAuthorize("hasRole('MODERATOR')")
    public PostEngagementAuditResponse review(@PathVariable UUID id, @PathVariable UUID assessmentId,
            @AuthenticationPrincipal Jwt jwt, @RequestBody ReviewRequest request) {
        return PostEngagementAuditResponse.fromRules(rules.review(TokenRoles.userId(jwt),
                TokenRoles.isRole(jwt, "moderator"), id, assessmentId, request.reason()));
    }

    private static boolean staff(Jwt jwt) {
        return TokenRoles.isAdmin(jwt) || TokenRoles.isRole(jwt, "moderator");
    }

    public record ReviewRequest(String reason) {}
}
