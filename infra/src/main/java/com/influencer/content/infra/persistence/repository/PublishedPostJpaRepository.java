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

    Optional<PublishedPostEntity> findByDraftId(UUID draftId);

    List<PublishedPostEntity> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc tenant ở SQL. */
    List<PublishedPostEntity> findByBusinessId(UUID businessId);

    List<PublishedPostEntity> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<PublishedPostEntity> findByKocId(UUID kocId);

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
}
