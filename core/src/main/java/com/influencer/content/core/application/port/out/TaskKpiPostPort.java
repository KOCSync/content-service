package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PlatformType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Bài đăng phục vụ job đo KPI nhiệm vụ (đăng + 7 ngày → campaign-service).
 * Trạng thái "đã báo" lưu ở cột {@code published_posts.kpi_reported_at}.
 */
public interface TaskKpiPostPort {

    /** Một bài VERIFIED thuộc nhiệm vụ {@code taskId} (qua draft → content_drafts.task_id). */
    record TaskPost(UUID postId, UUID taskId, UUID kocId, UUID campaignId, PlatformType platform,
                    String externalPostId, String postUrl, Instant publishedAt) {
    }

    /**
     * Mọi bài VERIFIED của các nhiệm vụ còn ít nhất một bài VERIFIED chưa báo
     * ({@code kpi_reported_at IS NULL} hoặc cũ hơn {@code published_at} — bài đăng lại).
     * Sắp theo taskId, postId.
     */
    List<TaskPost> findVerifiedPostsOfUnreportedTasks();

    /**
     * Đánh dấu đã báo, có điều kiện (chỉ bài VERIFIED còn "chưa báo") — chạy lại/2 pod cùng chạy
     * không ghi đè mốc cũ. Trả số dòng cập nhật.
     */
    int markReported(Collection<UUID> postIds, Instant reportedAt);
}
