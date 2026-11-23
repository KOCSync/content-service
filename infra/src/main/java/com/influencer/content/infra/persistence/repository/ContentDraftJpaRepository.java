package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.infra.persistence.entity.ContentDraftEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface ContentDraftJpaRepository extends JpaRepository<ContentDraftEntity, UUID> {

    List<ContentDraftEntity> findByCampaignIdAndKocIdOrderByVersionDesc(UUID campaignId, UUID kocId);

    List<ContentDraftEntity> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc tenant ở SQL. */
    List<ContentDraftEntity> findByBusinessId(UUID businessId);

    List<ContentDraftEntity> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<ContentDraftEntity> findByKocId(UUID kocId);

    List<ContentDraftEntity> findByTaskId(UUID taskId);

    ContentDraftEntity findTopByCampaignIdAndKocIdOrderByVersionDesc(UUID campaignId, UUID kocId);

    boolean existsByCampaignIdAndKocIdAndStatus(UUID campaignId, UUID kocId, DraftStatus status);

    boolean existsByPreviousDraftId(UUID previousDraftId);

    /** Cleanup retention — draft APPROVED nộp trước cutoff mà còn video. */
    @Query(value = """
            SELECT * FROM content_drafts
             WHERE video_file_path IS NOT NULL
               AND video_delete_after <= :now
               AND (video_legal_hold_until IS NULL OR video_legal_hold_until <= :now)
               AND (CAST(:lastId AS uuid) IS NULL OR id > CAST(:lastId AS uuid))
             ORDER BY id
             LIMIT :limit
            """, nativeQuery = true)
    List<ContentDraftEntity> findDueVideos(@Param("now") LocalDateTime now,
                                           @Param("lastId") UUID lastId,
                                           @Param("limit") int limit);

    List<ContentDraftEntity> findByCampaignIdAndVideoFilePathIsNotNull(UUID campaignId);

    List<ContentDraftEntity> findByKocIdAndVideoFilePathIsNotNull(UUID kocId);
}
