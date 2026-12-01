package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Một bình luận công khai đã lấy về từ provider bên thứ ba (hiện chỉ TikTok).
 *
 * <p>Lưu ý: dữ liệu do provider trả về, không phải TikTok API chính thức
 * (TikTok Display API không có endpoint đọc danh sách bình luận). Chỉ lưu
 * tạm để đối soát; không dùng làm bằng chứng duy nhất cho xử phạt.</p>
 *
 * <p>{@code authorName} là handle công khai (uniqueId) nếu provider trả về,
 * không phải danh tính đầy đủ; {@code authorAvatar} có thể null.</p>
 */
public record PostComment(
        UUID id,
        UUID postId,
        String commentId,
        String content,
        int likeCount,
        int replyCount,
        String authorName,
        String authorAvatar,
        Instant repliedAt,
        Instant fetchedAt) {
}
