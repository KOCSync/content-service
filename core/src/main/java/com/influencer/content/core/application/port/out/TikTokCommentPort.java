package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;

import java.time.Instant;
import java.util.List;

/**
 * Cổng ra lấy danh sách bình luận công khai của một video TikTok.
 *
 * <p>TikTok Display API chính thức không có endpoint liệt kê bình luận, nên
 * adapter dùng provider bên thứ ba. Implement mặc định {@link #NOT_CONFIGURED}
 * để dịch vụ vẫn chạy khi chưa cấu hình provider (endpoint trả về
 * {@code available=false} thay vì lỗi 500).</p>
 */
public interface TikTokCommentPort {

    /** Trần số bình luận mỗi lần lấy, để tránh chi phí và payload quá lớn. */
    int MAX_PAGE = 200;

    TikTokCommentPort NOT_CONFIGURED = new TikTokCommentPort() {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public CommentPage listComments(String postUrl, int maxCount) {
            throw new VerificationTemporarilyUnavailableException(
                    "TikTok comment provider is not configured", null);
        }
    };

    boolean isConfigured();

    /**
     * @param postUrl  URL công khai dạng https://www.tiktok.com/@user/video/{id}
     * @param maxCount số bình luận tối đa muốn lấy (adapter tự chặn ở {@link #MAX_PAGE})
     */
    CommentPage listComments(String postUrl, int maxCount);

    /** Một bình luận thô từ provider. */
    record VideoComment(String commentId, String text, int likeCount, int replyCount,
                        String authorName, String authorAvatar, Instant repliedAt) {
    }

    /** Một trang bình luận; {@code hasMore} cho biết còn dữ liệu provider chưa trả về. */
    record CommentPage(List<VideoComment> comments, boolean hasMore) {
    }
}
