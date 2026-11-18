package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Task view computed (F15) — tổng hợp từ publishing_obligation + draft + post.
 * Không có bảng riêng; không có nguồn sự thật thứ hai.
 */
public record TaskView(
        UUID taskId,
        UUID campaignId,
        UUID kocId,
        UUID businessId,
        Instant deadline,
        TaskStatus status,
        int requiredPosts,
        int verifiedPosts,
        String draftStatus,
        String postStatus) {
}