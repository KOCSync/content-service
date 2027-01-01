package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Right to erasure (GDPR) — force xoá video draft kể cả APPROVED.
 * Chỉ koc-service/support gọi qua internal secret (R9 pattern).
 */
@RestController
@RequestMapping("/api/v1/internal/content-drafts")
public class InternalDraftVideoController {

    private final ManageDraftUseCase drafts;
    private final byte[] internalSecret;

    public InternalDraftVideoController(ManageDraftUseCase drafts,
                                        @Value("${app.internal.secret}") String internalSecret) {
        this.drafts = drafts;
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.internal.secret (CONTENT_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @DeleteMapping("/{draftId}/video")
    public ResponseEntity<Map<String, Object>> forceDeleteVideo(
            @PathVariable UUID draftId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String secret) {
        if (!verifySecret(secret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("deleted", false));
        }
        UUID id = drafts.forceDeleteVideo(draftId).getId();
        return ResponseEntity.ok(Map.of("deleted", true, "draftId", id.toString()));
    }

    private boolean verifySecret(String secret) {
        if (secret == null || secret.isBlank()) return false;
        byte[] provided = secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(provided, internalSecret);
    }
}