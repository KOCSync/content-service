package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;

import java.math.BigDecimal;
import java.util.UUID;

/** Chống gian lận — 1 snapshot hiệu suất bài đăng lúc final-verify. */
public record PostPerformanceResponse(UUID postId, UUID kocId, UUID campaignId,
                                      Integer viewCount, Integer likeCount,
                                      Integer commentCount, Integer shareCount,
                                      BigDecimal engagementRate, Boolean passed,
                                      String snapshotType, BigDecimal likeRate, BigDecimal commentRate,
                                      BigDecimal shareRate, String anomalyStatus, String anomalyReasons,
                                      java.time.Instant checkedAt) {

    public static PostPerformanceResponse from(PostPerformanceSnapshot snapshot) {
        return new PostPerformanceResponse(snapshot.getPostId(), snapshot.getKocId(),
                snapshot.getCampaignId(), snapshot.getViewCount(), snapshot.getLikeCount(),
                snapshot.getCommentCount(), snapshot.getShareCount(),
                snapshot.getEngagementRate(), snapshot.isPassed(), snapshot.getSnapshotType().name(),
                snapshot.getLikeRate(), snapshot.getCommentRate(), snapshot.getShareRate(),
                snapshot.getAnomalyStatus().name(), snapshot.getAnomalyReasons(), snapshot.getCheckedAt());
    }
}
