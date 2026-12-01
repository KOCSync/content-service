package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.PostCommentsResponse;
import com.influencer.content.core.application.port.in.FetchPostCommentsUseCase;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Bình luận công khai của một bài đã đăng (nguồn: provider bên thứ ba, cache 1 giờ).
 *
 * <p>Quyền xem: KOC chủ bài / BUSINESS của chiến dịch / ADMIN / MODERATOR.
 * Khi chưa cấu hình provider, endpoint vẫn trả 200 với {@code available=false}
 * và mã {@code reason} để UI giải thích thay vì báo lỗi.</p>
 */
@RestController
@RequestMapping("/api/v1/published-posts/{id}/comments")
public class PostCommentController {

    private final FetchPostCommentsUseCase useCase;

    public PostCommentController(FetchPostCommentsUseCase useCase) {
        this.useCase = useCase;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN', 'MODERATOR')")
    public ResponseEntity<PostCommentsResponse> list(@PathVariable UUID id,
                                                     @AuthenticationPrincipal Jwt jwt) {
        var view = useCase.fetch(TokenRoles.userId(jwt), CallerBusinessId.of(jwt),
                TokenRoles.isRole(jwt, "koc"), TokenRoles.isRole(jwt, "moderator"), id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PostCommentsResponse.from(view));
    }
}
