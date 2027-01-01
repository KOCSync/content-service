package com.influencer.content.api.web;

import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.domain.model.PostStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * R9 — internal endpoint cho koc-service kiểm tra KOC có post đang chờ
 * final-verify không (để chặn unlink TikTok trốn kiểm tra).
 */
@RestController
@RequestMapping("/api/v1/internal/posts")
public class InternalPostController {

    private final PostRepositoryPort posts;
    private final ManagePostUseCase postUseCase;
    private final byte[] internalSecret;

    public InternalPostController(PostRepositoryPort posts, ManagePostUseCase postUseCase,
                                   @Value("${app.internal.secret}") String internalSecret) {
        this.posts = posts;
        this.postUseCase = postUseCase;
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.internal.secret (CONTENT_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * KOC có post TikTok VERIFIED chưa final-verify không?
     * Được gọi bởi koc-service trước khi allow unlink TikTok.
     */
    @GetMapping("/pending-final-verify")
    public ResponseEntity<Map<String, Boolean>> hasPendingFinalVerify(
            @RequestParam("kocId") UUID kocId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String secret) {
        if (!verifySecret(secret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("hasPending", false));
        }
        boolean hasPending = posts.findByKocId(kocId).stream()
                .anyMatch(p -> p.getStatus() == PostStatus.VERIFIED && p.getFinalVerifiedAt() == null);
        return ResponseEntity.ok(Map.of("hasPending", hasPending));
    }

    /** Fresh existence/ownership check used by payment-service immediately before payout. */
    @GetMapping("/payout-eligibility")
    public ResponseEntity<Map<String, Object>> payoutEligibility(
            @RequestParam("campaignId") UUID campaignId,
            @RequestParam("kocId") UUID kocId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String secret) {
        if (!verifySecret(secret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("eligible", false, "reason", "FORBIDDEN"));
        }
        ManagePostUseCase.PayoutVerificationResult result =
                postUseCase.verifyForPayout(campaignId, kocId);
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("eligible", result.eligible());
        if (result.reason() != null) body.put("reason", result.reason());
        if (result.postId() != null) body.put("postId", result.postId());
        return ResponseEntity.ok(body);
    }

    private boolean verifySecret(String secret) {
        if (secret == null || secret.isBlank()) return false;
        byte[] provided = secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(provided, internalSecret);
    }
}
