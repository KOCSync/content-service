package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.PostEngagementAudit;

import java.util.UUID;

/**
 * Đánh giá tương tác ảo của bài đăng (AI, tham khảo).
 *
 * <ul>
 *   <li>Xem kết quả: KOC chủ bài, BUSINESS của campaign, ADMIN, MODERATOR.</li>
 *   <li>Chạy phân tích: BUSINESS/ADMIN/MODERATOR (throttle 1 giờ/bài).</li>
 * </ul>
 */
public interface AuditEngagementUseCase {

    /** Kết quả mới nhất; {@code audit == null} khi bài chưa từng được đánh giá. */
    record View(PostEngagementAudit audit) { }

    /** Chạy (hoặc chạy lại) phân tích. Trả về bản ghi hiện tại; nếu đang chạy thì trả bản đang chạy. */
    View start(UUID callerUserId, UUID callerBusinessId, boolean isAdmin, boolean isModerator, UUID postId);

    /** Đọc kết quả mới nhất; nếu đang chạy thì hỏi AI rồi lưu. */
    View latest(UUID callerUserId, UUID callerBusinessId, boolean isKoc, boolean isModerator, UUID postId);
}
