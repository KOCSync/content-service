package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.service.YouTubePublishingService;
import com.influencer.content.core.application.port.out.YouTubeGatewayPort;
import com.influencer.content.core.application.port.out.YouTubeQueuePort.Job;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/content-drafts/{draftId}/youtube-post")
@PreAuthorize("hasRole('KOC')")
public class YouTubePublishingController {
    private final YouTubePublishingService service;
    public YouTubePublishingController(YouTubePublishingService service) { this.service = service; }
    public record Start(@NotNull UUID accountId, @NotNull YouTubeGatewayPort.Settings settings) { }
    /** Explicit safe projection: no upload URI, token, lease, fingerprint or storage URL. */
    public record View(UUID id, UUID draftId, UUID campaignId, UUID accountId, UUID postId, String status,
                       long uploadedBytes, long totalBytes, String videoId, String videoUrl,
                       Instant nextAttemptAt, String error, Instant updatedAt) { }
    private View view(Job j) {
        return new View(j.id(), j.draftId(), j.campaignId(), j.accountId(), j.postId(), j.status(), j.offset(), j.size(),
                j.videoId(), j.videoId() == null ? null : "https://www.youtube.com/watch?v=" + j.videoId(),
                j.nextAttemptAt(), j.error(), j.updatedAt());
    }
    @GetMapping public ResponseEntity<View> get(@PathVariable UUID draftId, @AuthenticationPrincipal Jwt jwt) {
        return service.find(TokenRoles.userId(jwt), draftId).map(j -> ResponseEntity.ok().header("Cache-Control", "no-store").body(view(j)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
    @PostMapping public ResponseEntity<View> start(@PathVariable UUID draftId, @Valid @RequestBody Start body,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.accepted().body(view(service.start(TokenRoles.userId(jwt), draftId, body.accountId(), body.settings())));
    }
    @PostMapping("/retry") public View retry(@PathVariable UUID draftId, @AuthenticationPrincipal Jwt jwt) {
        return view(service.retry(TokenRoles.userId(jwt), draftId));
    }
    @ExceptionHandler(YouTubeGatewayPort.Failure.class)
    public ResponseEntity<?> rejection(YouTubeGatewayPort.Failure e) {
        int status = e.code().startsWith("QUOTA_") ? 429 : "PUBLISHING_DISABLED".equals(e.code()) ? 503 : 422;
        String message = switch (e.code()) {
            case "REAUTH_REQUIRED", "PERMISSION_REQUIRED" -> "Vui lòng xác thực lại YouTube và cấp quyền đăng video.";
            case "PUBLISHING_DISABLED" -> "Đăng YouTube chưa được bật trên hệ thống.";
            case "KYC_REQUIRED" -> "Cần hoàn tất xác minh danh tính trước khi đăng YouTube.";
            default -> "Chưa thể đăng YouTube. Vui lòng kiểm tra quyền tài khoản và thử lại.";
        };
        return ResponseEntity.status(status).body(java.util.Map.of("code", e.code(), "detail", message));
    }
}
