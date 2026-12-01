package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lưu caption mới nhất của bài (title / description / hashtags lấy từ API nền tảng ở job snapshot hằng ngày),
 * để gửi sang AI tính độ hấp ngạch. Mỗi bài 1 dòng, ghi đè.
 */
public interface PostCaptionPort {

    PostCaptionPort NO_OP = new PostCaptionPort() {
        @Override
        public void upsert(UUID postId, UUID kocId, String title, String description, List<String> hashtags,
                           Instant now) { }

        @Override
        public Optional<Caption> find(UUID postId) {
            return Optional.empty();
        }
    };

    record Caption(String title, String description, List<String> hashtags) { }

    void upsert(UUID postId, UUID kocId, String title, String description, List<String> hashtags, Instant now);

    /** Caption đã lưu của bài (rỗng nếu chưa thu thập được). */
    default Optional<Caption> find(UUID postId) {
        return Optional.empty();
    }
}
