package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Lưu caption mới nhất của bài (title / description / hashtags lấy từ API nền tảng ở job snapshot hằng ngày),
 * để gửi sang AI tính độ hợp ngách. Mỗi bài 1 dòng, ghi đè.
 */
public interface PostCaptionPort {

    PostCaptionPort NO_OP = (postId, kocId, title, description, hashtags, now) -> { };

    void upsert(UUID postId, UUID kocId, String title, String description, List<String> hashtags, Instant now);
}
