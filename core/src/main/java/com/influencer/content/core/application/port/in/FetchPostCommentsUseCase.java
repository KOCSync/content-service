package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.PostComment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Lấy bình luận công khai của một bài đã đăng (cache 1 giờ/bài).
 *
 * <p>Quyền: KOC chủ bài, BUSINESS của chiến dịch, ADMIN, MODERATOR.</p>
 */
public interface FetchPostCommentsUseCase {

    int MAX_COMMENTS = 100;

    View fetch(UUID callerUserId, UUID callerBusinessId, boolean isKoc, boolean isModerator,
               UUID postId);

    /**
     * @param available false khi chưa cấu hình provider hoặc nền tảng không hỗ trợ
     * @param stale     true khi trả dữ liệu cache cũ do provider không cấu hình/lỗi
     * @param reason    mã lý do khi không lấy mới được (null nếu dữ liệu tươi)
     */
    record View(boolean available, boolean stale, Instant fetchedAt, List<PostComment> comments,
                String reason) {
    }
}
