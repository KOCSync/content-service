package com.influencer.content.api.web;

import com.influencer.content.core.application.port.out.ClickEventRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.model.ClickEvent;
import com.influencer.content.core.domain.model.PublishedPost;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Chống gian lận KOC tầng 1 — tracking URL công khai (không JWT):
 * {@code GET /api/v1/tracking/{postId}} → ghi {@code click_events} (append-only)
 * rồi redirect 302 tới URL bài đăng thật. Doanh nghiệp dùng số click đo
 * hiệu suất bài KOC; người xem bài không cần JWT.
 */
@RestController
@RequestMapping("/api/v1/tracking")
public class TrackingController {

    private final PostRepositoryPort posts;
    private final ClickEventRepositoryPort clicks;
    private final Clock clock;

    public TrackingController(PostRepositoryPort posts,
                              ClickEventRepositoryPort clicks,
                              Clock clock) {
        this.posts = posts;
        this.clicks = clicks;
        this.clock = clock;
    }

    /** Người dùng bấm short link → đếm + redirect tới bài đăng thật. */
    @GetMapping("/{postId}")
    public ResponseEntity<Void> redirect(@PathVariable UUID postId,
                                         @RequestParam(name = "ref", required = false) String ref,
                                         HttpServletRequest request) {
        PublishedPost post = posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Không tìm thấy post " + postId));
        clicks.save(ClickEvent.create(postId, post.getKocId(), post.getCampaignId(), ref,
                anonymizeIp(request), userAgent(request), Instant.now()));
        if (post.getPostUrl() == null || post.getPostUrl().isBlank()) {
            throw new PostNotFoundException("Post chưa có URL bài đăng thật — không thể redirect");
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(post.getPostUrl()))
                .build();
    }

    /** Doanh nghiệp/KOC xem tổng số click của 1 bài (công khai vì short link cũng công khai). */
    @GetMapping("/{postId}/count")
    public Map<String, Long> count(@PathVariable UUID postId) {
        return Map.of("clicks", clicks.countByPostId(postId));
    }

    /** IPv4 → /24 (IPv6 → /64) trước khi lưu — directives data privacy. */
    private static String anonymizeIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        if (ip == null || ip.isBlank()) {
            ip = request.getRemoteAddr();
        }
        if (ip == null) {
            return null;
        }
        if (ip.contains(":")) {
            String[] parts = ip.split(":");
            return parts.length > 4
                    ? String.join(":", java.util.Arrays.copyOfRange(parts, 0, 5)) + "::"
                    : ip;
        }
        String[] octets = ip.split("\\.");
        return octets.length == 4 ? octets[0] + "." + octets[1] + "." + octets[2] + ".0" : ip;
    }

    private static String userAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        return ua == null ? null : ua.trim();
    }
}
