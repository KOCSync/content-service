package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.PostPerformanceSnapshotJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;
import java.time.Instant;

public interface PostPerformanceSnapshotJpaRepository
        extends JpaRepository<PostPerformanceSnapshotJpaEntity, UUID> {

    List<PostPerformanceSnapshotJpaEntity> findByPostIdOrderByCheckedAtDesc(UUID postId);
    /** Một daily snapshot mới nhất cho mỗi bài đủ tuổi cùng platform, rồi lấy 30 bài gần nhất. */
    @Query(value = """
            SELECT latest.*
            FROM (
                SELECT DISTINCT ON (pps.post_id) pps.*
                FROM post_performance_snapshots pps
                JOIN published_posts post ON post.id = pps.post_id
                WHERE pps.koc_id = :kocId
                  AND pps.snapshot_type = 'DAILY'
                  AND pps.post_id <> :excludedPostId
                  AND post.platform = :platform
                  AND post.published_at <= :publishedBefore
                ORDER BY pps.post_id, pps.checked_at DESC, pps.id DESC
            ) latest
            ORDER BY latest.checked_at DESC, latest.id DESC
            LIMIT 30
            """, nativeQuery = true)
    List<PostPerformanceSnapshotJpaEntity> findLatestDailySnapshotsByDistinctPost(
            @Param("kocId") UUID kocId, @Param("platform") String platform,
            @Param("excludedPostId") UUID excludedPostId,
            @Param("publishedBefore") Instant publishedBefore);
    List<PostPerformanceSnapshotJpaEntity> findByCampaignIdOrderByCheckedAtDesc(UUID campaignId);

    /**
     * Thống kê theo post trong 1 campaign: tổng số snapshot + anomaly_status của
     * snapshot gần nhất (theo checked_at, id). Một dòng / post có snapshot.
     */
    @Query(value = """
            SELECT stats.post_id AS "postId",
                   stats.snapshot_count AS "snapshotCount",
                   stats.latest_anomaly AS "latestAnomaly"
            FROM (
                SELECT DISTINCT ON (pps.post_id) pps.post_id,
                       count(*) OVER (PARTITION BY pps.post_id) AS snapshot_count,
                       pps.anomaly_status AS latest_anomaly
                FROM post_performance_snapshots pps
                JOIN published_posts p ON p.id = pps.post_id
                WHERE p.campaign_id = :campaignId
                ORDER BY pps.post_id, pps.checked_at DESC, pps.id DESC
            ) stats
            """, nativeQuery = true)
    List<PostSnapshotStatsProjection> findSnapshotStatsByCampaignId(@Param("campaignId") UUID campaignId);
}
