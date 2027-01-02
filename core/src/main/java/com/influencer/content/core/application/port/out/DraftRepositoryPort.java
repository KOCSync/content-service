package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentDraft;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DraftRepositoryPort {

    ContentDraft save(ContentDraft draft);

    Optional<ContentDraft> findById(UUID id);

    /** Lịch sử submission của 1 KOC trong campaign — version giảm dần. */
    List<ContentDraft> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    List<ContentDraft> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc theo tenant ngay ở SQL (thay findAll + lọc trong RAM). */
    List<ContentDraft> findByBusinessId(UUID businessId);

    List<ContentDraft> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    boolean hasUnownedDrafts(UUID campaignId);

    void assignUnownedDrafts(UUID campaignId, UUID verifiedBusinessId);

    /** KOC xem draft của chính mình (GET /content-drafts không kèm campaign). */
    List<ContentDraft> findByKocId(UUID kocId);

    /** Draft của một task — mỗi task có nhiều version draft. */
    List<ContentDraft> findByTaskId(UUID taskId);

    List<ContentDraft> findAll();

    /** Version lớn nhất đã nộp (0 nếu chưa có) — cấp version mới = max + 1. */
    int findMaxVersion(UUID campaignId, UUID kocId);

    /** Còn draft đang chờ review (SUBMITTED) cho campaign + KOC này? */
    boolean existsSubmitted(UUID campaignId, UUID kocId);

    /** Còn draft SUBMITTED cho task này? taskId null → luôn false. */
    default boolean existsSubmittedByTaskId(UUID taskId) {
        return false;
    }

    /** Một draft chỉ được có tối đa một bản kế tiếp. */
    default boolean existsByPreviousDraftId(UUID previousDraftId) {
        return false;
    }

    /**
     * Job lưu trữ: bản nháp còn tệp trên upload-service (chưa xoá), {@code video_delete_after <= now},
     * không có legal hold còn hiệu lực; keyset theo id (sau {@code lastId}), tối đa {@code limit}.
     */
    default List<ContentDraft> findDueVideos(java.time.Instant now, UUID lastId, int limit) {
        return List.of();
    }

    default List<ContentDraft> findVideosByCampaignId(UUID campaignId) {
        return List.of();
    }

    default List<ContentDraft> findVideosByKocId(UUID kocId) {
        return List.of();
    }

}
