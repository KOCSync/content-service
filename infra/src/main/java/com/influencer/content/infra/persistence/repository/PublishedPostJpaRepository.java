package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.infra.persistence.entity.PublishedPostEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PublishedPostJpaRepository extends JpaRepository<PublishedPostEntity, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PublishedPostEntity p where p.id = :id")
    Optional<PublishedPostEntity> findByIdForUpdate(@Param("id") UUID id);

    Optional<PublishedPostEntity> findFirstByDraftIdOrderByIdAsc(UUID draftId);
    Optional<PublishedPostEntity> findByDraftIdAndPlatform(UUID draftId, com.influencer.content.core.domain.model.PlatformType platform);

    List<PublishedPostEntity> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc tenant ở SQL. */
    List<PublishedPostEntity> findByBusinessId(UUID businessId);

    List<PublishedPostEntity> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<PublishedPostEntity> findByKocId(UUID kocId);

    /** Bảng "Bài đã đăng" cho Business — toàn bộ post của campaign, mới nhất trước. */
    List<PublishedPostEntity> findByCampaignIdOrderByPublishedAtDesc(UUID campaignId);

    /** BIZ-5 — đối chiếu unique index UNIQUE(platform, post_url) trước khi ghi. */
    boolean existsByPlatformAndPostUrlAndIdNot(PlatformType platform, String postUrl, UUID id);

    boolean existsByPlatformAndExternalPostIdAndIdNot(
            PlatformType platform, String externalPostId, UUID id);

    /** F15 batch query — task view tránh N+1. */
    List<PublishedPostEntity> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    @Query(value = """
            SELECT * FROM published_posts
            WHERE status = 'VERIFIED'
              AND post_url IS NOT NULL
              AND final_verified_at IS NULL
            ORDER BY id
            LIMIT :limit
            """, nativeQuery = true)
    List<PublishedPostEntity> findFirstVerificationCandidates(@Param("limit") int limit);

    @Query(value = """
            SELECT * FROM published_posts
            WHERE status = 'VERIFIED'
              AND post_url IS NOT NULL
              AND final_verified_at IS NULL
              AND id > :lastId
            ORDER BY id
            LIMIT :limit
            """, nativeQuery = true)
    List<PublishedPostEntity> findVerificationCandidatesAfter(
            @Param("lastId") UUID lastId, @Param("limit") int limit);

    @Query("""
            SELECT p FROM PublishedPostEntity p
            WHERE p.campaignId = :campaignId
              AND p.kocId = :kocId
              AND p.status = com.influencer.content.core.domain.model.PostStatus.VERIFIED
              AND p.postUrl IS NOT NULL
            ORDER BY p.id
            """)
    List<PublishedPostEntity> findPayoutCandidates(
            @Param("campaignId") UUID campaignId, @Param("kocId") UUID kocId);

    /**
     * Ghi bản sao số liệu mới nhất từ snapshot, chỉ khi snapshot không cũ hơn
     * bản đang lưu (checkedAt >= latest_fetched_at) — chống ghi đè ngược thứ tự.
     * Cùng transaction với INSERT snapshot (gọi từ PostPerformancePersistenceAdapter).
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = false)
    @Query(value = """
            UPDATE published_posts
               SET latest_view_count = :viewCount,
                   latest_like_count = :likeCount,
                   latest_comment_count = :commentCount,
                   latest_share_count = :shareCount,
                   latest_engagement_rate = :engagementRate,
                   latest_fetched_at = :fetchedAt
             WHERE id = :postId
               AND (latest_fetched_at IS NULL OR latest_fetched_at <= :fetchedAt)
            """, nativeQuery = true)
    int updateLatestMetrics(@Param("postId") UUID postId,
                            @Param("viewCount") Integer viewCount,
                            @Param("likeCount") Integer likeCount,
                            @Param("commentCount") Integer commentCount,
                            @Param("shareCount") Integer shareCount,
                            @Param("engagementRate") java.math.BigDecimal engagementRate,
                            @Param("fetchedAt") java.time.Instant fetchedAt);
}
