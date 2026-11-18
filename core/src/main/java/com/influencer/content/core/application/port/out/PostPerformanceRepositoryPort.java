package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;

import java.util.List;
import java.util.UUID;
import java.time.Instant;
import com.influencer.content.core.domain.model.PlatformType;

/** Snapshot hiệu suất bài đăng — append-only (mỗi lần final-verify 1 dòng). */
public interface PostPerformanceRepositoryPort {

    void save(PostPerformanceSnapshot snapshot);

    List<PostPerformanceSnapshot> findByPostId(UUID postId);
    /**
     * Daily snapshot mới nhất của tối đa 30 bài khác nhau thuộc KOC và cùng platform,
     * không gồm bài đang được đánh giá và chỉ gồm bài đủ tuổi. Mỗi postId đóng góp
     * đúng một mẫu baseline.
     */
    default List<PostPerformanceSnapshot> findDailyBaseline(UUID kocId, PlatformType platform,
                                                             UUID excludedPostId,
                                                             Instant publishedBefore) {
        return List.of();
    }
    default List<PostPerformanceSnapshot> findByCampaignId(UUID campaignId) { return List.of(); }
}
