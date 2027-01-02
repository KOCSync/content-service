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

    /**
     * Bản nháp còn tệp (upload-service, link Cloudinary cũ hoặc video pod cũ) chưa bị job lưu trữ xoá —
     * để đặt hạn xoá khi campaign kết thúc / KOC xoá hồ sơ.
     */
    @Query("""
            SELECT d FROM ContentDraftEntity d
             WHERE d.campaignId = :campaignId AND d.videoDeletedAt IS NULL
               AND (d.uploadFileId IS NOT NULL OR d.videoFilePath IS NOT NULL
                    OR d.mediaUrl LIKE 'https://api.cloudinary.com/%')
            """)
    List<ContentDraftEntity> findRetainedFilesByCampaignId(@Param("campaignId") UUID campaignId);

    @Query("""
            SELECT d FROM ContentDraftEntity d
             WHERE d.kocId = :kocId AND d.videoDeletedAt IS NULL
               AND (d.uploadFileId IS NOT NULL OR d.videoFilePath IS NOT NULL
                    OR d.mediaUrl LIKE 'https://api.cloudinary.com/%')
            """)
    List<ContentDraftEntity> findRetainedFilesByKocId(@Param("kocId") UUID kocId);

    /**
     * Job lưu trữ: bản nháp còn tệp trên upload-service (upload_file_id hoặc link Cloudinary cũ), chưa xoá,
     * đã tới hạn, không có legal hold còn hiệu lực. Keyset theo id.
     */
    @Query(value = """
            SELECT * FROM content_drafts
             WHERE video_deleted_at IS NULL
               AND (upload_file_id IS NOT NULL OR media_url LIKE 'https://api.cloudinary.com/%')
               AND video_delete_after IS NOT NULL
               AND video_delete_after <= :now
               AND (video_legal_hold_until IS NULL OR video_legal_hold_until <= :now)
               AND (CAST(:lastId AS uuid) IS NULL OR id > CAST(:lastId AS uuid))
             ORDER BY id
             LIMIT :limit
            """, nativeQuery = true)
    List<ContentDraftEntity> findDueVideos(@Param("now") LocalDateTime now,
                                           @Param("lastId") UUID lastId,
                                           @Param("limit") int limit);

    /** Mọi bản nháp đang trỏ cùng tệp upload-service (nộp lại có thể dùng lại fileId). */
    List<ContentDraftEntity> findByUploadFileId(UUID uploadFileId);

    /** Đánh dấu đã xoá tệp bằng UPDATE riêng (không ghi đè hold / hạn xoá do luồng khác vừa đổi). */
    @Modifying
    @Query("""
            UPDATE ContentDraftEntity d SET d.videoDeletedAt = :at
             WHERE d.id IN :ids AND d.videoDeletedAt IS NULL
            """)
    int markVideoDeleted(@Param("ids") java.util.Collection<UUID> ids, @Param("at") LocalDateTime at);
}
