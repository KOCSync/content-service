package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.DraftAiReviewResponse;
import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * AI kiểm tra bản nháp theo mô tả nhiệm vụ + brand guideline (koc-scoring / Gemini).
 * Chỉ là đánh giá khách quan để tham khảo — KHÔNG đổi trạng thái bản nháp, business vẫn duyệt cuối.
 *
 * <ul>
 *   <li>POST: KOC chủ bản nháp chạy (tối đa 3 lượt / bản nháp; đang chạy dở thì trả lượt đó).</li>
 *   <li>GET: KOC chủ / business của chiến dịch / admin — lượt mới nhất (đang chạy thì hỏi AI rồi trả).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/content-drafts/{id}/ai-review")
public class DraftAiReviewController {

    private final DraftAiReviewUseCase useCase;

    public DraftAiReviewController(DraftAiReviewUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    @PreAuthorize("hasRole('KOC')")
    public ResponseEntity<DraftAiReviewResponse> start(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        var view = useCase.start(TokenRoles.userId(jwt), TokenRoles.isRole(jwt, "koc"), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(DraftAiReviewResponse.from(id, view));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN')")
    public ResponseEntity<DraftAiReviewResponse> latest(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        var view = useCase.latest(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), TokenRoles.isRole(jwt, "koc"), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(DraftAiReviewResponse.from(id, view));
    }
}
