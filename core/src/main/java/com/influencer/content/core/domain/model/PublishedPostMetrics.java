package com.influencer.content.core.domain.model;

/**
 * Dòng bảng "Bài đã đăng" cho Business trên Campaign Detail: bài đã đăng kèm
 * bản sao số liệu mới nhất (latest_* trên published_posts) + tổng số snapshot
 * + trạng thái bất thường của snapshot gần nhất + định danh KOC.
 *
 * <p>{@code snapshotCount} + {@code latestAnomalyStatus} tổng hợp từ
 * post_performance_snapshots; các trường số liệu đọc trực tiếp từ published_posts
 * (không JOIN).</p>
 */
public record PublishedPostMetrics(PublishedPost post, long snapshotCount,
                                   String latestAnomalyStatus, String kocCode, String kocName) {

    public PublishedPostMetrics withKocIdentity(String code, String name) {
        return new PublishedPostMetrics(post, snapshotCount, latestAnomalyStatus, code, name);
    }
}
