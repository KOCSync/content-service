package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PostEngagementAudit;

import java.util.Optional;
import java.util.UUID;

/** Lưu / đọc kết quả đánh giá tương tác ảo (append theo runNo). */
public interface PostEngagementAuditRepositoryPort {

    PostEngagementAudit save(PostEngagementAudit audit);

    Optional<PostEngagementAudit> findLatestByPostId(UUID postId);

    Optional<PostEngagementAudit> findByJobId(String jobId);

    long countByPostId(UUID postId);

    /** Các bản ghi còn chờ (dùng cho scheduler hỏi lại trạng thái job). */
    java.util.List<PostEngagementAudit> findPending(int limit);
}
