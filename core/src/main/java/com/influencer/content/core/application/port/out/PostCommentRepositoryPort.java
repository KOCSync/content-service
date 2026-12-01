package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PostComment;

import java.util.List;
import java.util.UUID;

/** Lưu tạm bình luận theo bài (cache có TTL, thay thế toàn bộ mỗi lần lấy mới). */
public interface PostCommentRepositoryPort {

    List<PostComment> findByPostId(UUID postId);

    /**
     * Thay toàn bộ bình luận của một bài bằng {@code comments} (xoá trước, ghi sau)
     * trong cùng một transaction để không lẫn dữ liệu cũ/mới.
     */
    void replaceForPost(UUID postId, List<PostComment> comments);
}
