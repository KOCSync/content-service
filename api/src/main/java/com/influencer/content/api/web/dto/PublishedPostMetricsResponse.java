package com.influencer.content.api.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishedPostMetrics;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Một dòng bảng "Bài đã đăng" của Business: bài đã đăng + số liệu mới nhất
 * (latest_*) + tổng số snapshot + trạng thái bất thường gần nhất + mã/tên KOC.
 * {@link JsonInclude} bỏ các trường null (chưa có số liệu) khỏi JSON.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublishedPostMetricsResponse(
        UUID id,
        String externalPostId,
        String postUrl,
        String platform,
        String kocCode,
        String kocName,
        Instant publishedAt,
        Integer latestViewCount,
        Integer latestLikeCount,
        Integer latestCommentCount,
        Integer latestShareCount,
        BigDecimal latestEngagementRate,
        Instant latestFetchedAt,
        long snapshotCount,
        String anomalyStatus,
        String status) {

    public static PublishedPostMetricsResponse from(PublishedPostMetrics metrics) {
        PublishedPost post = metrics.post();
        return new PublishedPostMetricsResponse(
                post.getId(),
                post.getExternalPostId(),
                post.getPostUrl(),
                post.getPlatform() == null ? null : post.getPlatform().name(),
                metrics.kocCode(),
                metrics.kocName(),
                post.getPublishedAt(),
                post.getLatestViewCount(),
                post.getLatestLikeCount(),
                post.getLatestCommentCount(),
                post.getLatestShareCount(),
                post.getLatestEngagementRate(),
                post.getLatestFetchedAt(),
                metrics.snapshotCount(),
                metrics.latestAnomalyStatus(),
                post.getStatus().name());
    }
}
