package com.influencer.content.api.web;

import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

/**
 * Internal cho campaign-service: task đã có bản nháp nào chưa (chặn Business xoá task quá hạn chưa bắt đầu mà KOC
 * đã nộp nháp). Xác thực bằng internal secret (CONTENT_INTERNAL_SECRET) qua {@code X-Internal-Secret}, hoặc
 * {@code Authorization} như {@link InternalPostController}. Sai / thiếu secret → 403.
 */
@RestController
@RequestMapping("/api/v1/internal/tasks")
public class InternalTaskDraftController {

    private final DraftRepositoryPort drafts;
    private final byte[] internalSecret;

    public InternalTaskDraftController(DraftRepositoryPort drafts,
                                       @Value("${app.internal.secret}") String internalSecret) {
        this.drafts = drafts;
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.internal.secret (CONTENT_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/{taskId}/drafts/exists")
    public ResponseEntity<Map<String, Boolean>> draftsExist(
            @PathVariable UUID taskId,
            @RequestHeader(value = "X-Internal-Secret", required = false) String headerSecret,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!verify(headerSecret) && !verify(authorization)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(Map.of("exists", drafts.existsByTaskId(taskId)));
    }

    private boolean verify(String secret) {
        if (secret == null || secret.isBlank()) return false;
        return MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), internalSecret);
    }
}
