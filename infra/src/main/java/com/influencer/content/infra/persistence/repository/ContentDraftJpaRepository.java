package com.influencer.content.infra.persistence.repository;

import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.infra.persistence.entity.ContentDraftEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    boolean existsByCampaignIdAndBusinessIdIsNull(UUID campaignId);

    @Modifying
    @Query("""
            UPDATE ContentDraftEntity d SET d.businessId = :businessId
            WHERE d.campaignId = :campaignId AND d.businessId IS NULL
            """)
    void assignUnownedDrafts(@Param("campaignId") UUID campaignId, @Param("businessId") UUID businessId);

    List<ContentDraftEntity> findByKocId(UUID kocId);

    List<ContentDraftEntity> findByTaskId(UUID taskId);

    ContentDraftEntity findTopByCampaignIdAndKocIdOrderByVersionDesc(UUID campaignId, UUID kocId);

    boolean existsByCampaignIdAndKocIdAndStatus(UUID campaignId, UUID kocId, DraftStatus status);

    boolean existsByTaskId(UUID taskId);

    boolean existsByTaskIdAndStatus(UUID taskId, DraftStatus status);

    boolean existsByPreviousDraftId(UUID previousDraftId);

    List<ContentDraftEntity> findByCampaignIdAndVideoFilePathIsNotNull(UUID campaignId);

    List<ContentDraftEntity> findByKocIdAndVideoFilePathIsNotNull(UUID kocId);
}
