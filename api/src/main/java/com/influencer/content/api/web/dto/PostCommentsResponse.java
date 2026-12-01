package com.influencer.content.api.web.dto;

import com.influencer.content.core.application.port.in.FetchPostCommentsUseCase.View;
import com.influencer.content.core.domain.model.PostComment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Bình luận công khai (cache 1 giờ). {@code available=false} là trạng thái hợp lệ
 * (chưa cấu hình provider / nền tảng chưa hỗ trợ), không phải lỗi.
 */
public record PostCommentsResponse(
        boolean available,
        boolean stale,
        Instant fetchedAt,
        String reason,
        List<Comment> comments) {

    public static PostCommentsResponse from(View view) {
        return new PostCommentsResponse(view.available(), view.stale(), view.fetchedAt(),
                view.reason(),
                view.comments().stream().map(Comment::from).toList());
    }

    public record Comment(
            UUID id,
            String commentId,
            String content,
            int likeCount,
            int replyCount,
            String authorName,
            String authorAvatar,
            Instant repliedAt) {

        static Comment from(PostComment c) {
            return new Comment(c.id(), c.commentId(), c.content(), c.likeCount(), c.replyCount(),
                    c.authorName(), c.authorAvatar(), c.repliedAt());
        }
    }
}
